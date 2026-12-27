package com.ddd4j.infrastructure.subscriber.event;

import com.ddd4j.domain.datasource.DataSourceRoute;
import com.ddd4j.domain.event.EventCacheEvictor;
import com.ddd4j.domain.event.EventTable;
import com.ddd4j.domain.event.RecordStore;
import com.ddd4j.domain.event.SyncRecord;
import com.ddd4j.infrastructure.persistence.entity.event.StoredEventEntity;
import com.ddd4j.infrastructure.persistence.event.GenericEventStore;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.SmartLifecycle;
import org.springframework.data.redis.connection.stream.ReadOffset;
import org.springframework.data.redis.connection.stream.RecordId;
import org.springframework.data.redis.connection.stream.StreamOffset;
import org.springframework.data.redis.connection.stream.StreamReadOptions;
import org.springframework.data.redis.core.ReactiveRedisTemplate;
import org.springframework.stereotype.Component;
import reactor.core.Disposable;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.publisher.Sinks;
import reactor.core.scheduler.Schedulers;

import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Slf4j
@Component
@RequiredArgsConstructor
public class AuthEventConsumer implements SmartLifecycle {

    private static final List<EventTable> TABLES = List.of(
            EventTable.SYS_USER,
            EventTable.SYS_USER_ROLE,
            EventTable.SYS_USER_POST,
            EventTable.SYS_ROLE,
            EventTable.SYS_MENU,
            EventTable.PERMISSION_ROW,
            EventTable.PERMISSION_SCOPE,
            EventTable.PERMISSION_COLUMN
    );

    private static final Duration POLL_INTERVAL = Duration.ofSeconds(1);

    private static final Duration STREAM_BLOCK = Duration.ofSeconds(2);

    private static final int STREAM_COUNT = 32;

    private static final int MAX_RECORDS_PER_TICK = 100;

    private static final int MAX_RETRY_COUNT = 3;

    private static final int LAST_ERROR_MAX_LENGTH = 1000;

    private final RecordStore recordStore;

    private final GenericEventStore eventStore;

    private final AuthEventProjectionApplier projectionApplier;

    private final EventCacheEvictor cacheEvictor;

    private final ReactiveRedisTemplate<String, String> redisTemplate;

    private volatile boolean running;

    private final Map<EventTable, TableLoop> loops = new LinkedHashMap<>();

    private Disposable pollSubscription;

    @Override
    public int getPhase() {
        return 100;
    }

    @Override
    public void start() {
        if (running) {
            return;
        }
        running = true;
        for (EventTable table : TABLES) {
            TableLoop loop = new TableLoop(table);
            loops.put(table, loop);
            loop.start();
        }
        this.pollSubscription = Flux.interval(POLL_INTERVAL, Schedulers.boundedElastic())
                .subscribe(tick -> loops.values().forEach(loop -> loop.wakeup("poll")));
        log.info("[EVENT-CONSUMER] auth tables loop started");
    }

    @Override
    public void stop() {
        running = false;
        if (pollSubscription != null) {
            pollSubscription.dispose();
            pollSubscription = null;
        }
        loops.values().forEach(TableLoop::stop);
        loops.clear();
        log.info("[EVENT-CONSUMER] auth tables loop stopped");
    }

    @Override
    public boolean isRunning() {
        return running;
    }

    private Mono<Void> drain(EventTable table, int remaining) {
        if (remaining <= 0) {
            return Mono.empty();
        }
        return DataSourceRoute.write(recordStore.findOldestUnconfirmed(table.eventTable()).next()
                .flatMap(record -> handle(table, record).then(drain(table, remaining - 1))))
                .then();
    }

    private Mono<Void> handle(EventTable table, SyncRecord record) {
        if (record.status() == SyncRecord.STATUS_UNPUBLISHED) {
            return Mono.empty();
        }
        return recordStore.markReceived(record.id())
                .flatMap(received -> {
                    if (!received) {
                        return Mono.empty();
                    }
                    return eventStore.findByEventId(table.eventTable(), record.eventId())
                            .switchIfEmpty(Mono.error(new IllegalStateException(
                                    "event not found: " + table.eventTable() + "#" + record.eventId())))
                            .flatMap(entity -> projectionApplier.apply(table.businessTable(), entity))
                            .flatMap(result -> finish(table, record, result))
                            .onErrorResume(error -> failAndKeepRetry(table, record, error));
                });
    }

    private Mono<Void> finish(EventTable table, SyncRecord record, AuthEventProjectionApplier.ApplyResult result) {
        return switch (result.type()) {
            case APPLIED, IGNORED -> confirm(table, record, result);
            case MISSING_ROW -> recordStore.markUpdateZeroRows(record.id(),
                            lastError("EVENT_ENTITY_NOT_FOUND", result.detail()))
                    .doOnNext(updated -> log.warn(
                            "[EVENT-CONSUMER] {} record id={} update zero rows event id={}, marked -2",
                            table.eventTable(), record.id(), record.eventId()))
                    .then()
                    .onErrorResume(error -> logOnly(table, record, "mark -2", error));
            case UNSUPPORTED -> recordStore.markFailed(record.id(),
                            lastError("EVENT_ACTION_UNSUPPORTED", result.detail()), MAX_RETRY_COUNT)
                    .doOnNext(updated -> log.warn(
                            "[EVENT-CONSUMER] {} record id={} unsupported event type, retry counted",
                            table.eventTable(), record.id()))
                    .then()
                    .onErrorResume(error -> logOnly(table, record, "mark failed", error));
            case INVALID_DATA -> recordStore.markFailed(record.id(),
                            lastError("SYNC_REPLAY_FAILED", result.detail()), MAX_RETRY_COUNT)
                    .doOnNext(updated -> log.warn(
                            "[EVENT-CONSUMER] {} record id={} invalid event data, retry counted",
                            table.eventTable(), record.id()))
                    .then()
                    .onErrorResume(error -> logOnly(table, record, "mark failed", error));
        };
    }

    private Mono<Void> confirm(EventTable table, SyncRecord record, AuthEventProjectionApplier.ApplyResult result) {
        return recordStore.markConfirmed(record.id())
                .flatMap(confirmed -> {
                    if (!confirmed) {
                        log.debug("[EVENT-CONSUMER] {} record id={} state changed before ack",
                                table.eventTable(), record.id());
                        return Mono.empty();
                    }
                    log.info("[EVENT-CONSUMER] {} record id={} event id={} confirmed ({})",
                            table.eventTable(), record.id(), record.eventId(), result.detail());
                    return cacheEvictor.evict(table.businessTable())
                            .onErrorResume(error -> {
                                log.warn("[EVENT-CONSUMER] {} clear cache failed: {}",
                                        table.eventTable(), error.getMessage());
                                return Mono.empty();
                            });
                });
    }

    private Mono<Void> failAndKeepRetry(EventTable table, SyncRecord record, Throwable error) {
        String message = lastError("SYNC_REPLAY_FAILED", error.getMessage());
        return recordStore.markFailed(record.id(), message, MAX_RETRY_COUNT)
                .doOnNext(updated -> log.warn(
                        "[EVENT-CONSUMER] {} record id={} apply failed: {}",
                        table.eventTable(), record.id(), error.getMessage()))
                .then()
                .onErrorResume(markError -> logOnly(table, record, "mark failed", markError));
    }

    private Mono<Void> logOnly(EventTable table, SyncRecord record, String action, Throwable error) {
        log.warn("[EVENT-CONSUMER] {} record id={} {} failed: {}",
                table.eventTable(), record.id(), action, error.getMessage());
        return Mono.empty();
    }

    private String lastError(String code, String detail) {
        String message = code + ": " + (detail == null ? "" : detail);
        return message.length() > LAST_ERROR_MAX_LENGTH
                ? message.substring(0, LAST_ERROR_MAX_LENGTH) : message;
    }

    private final class TableLoop {

        private final EventTable table;

        private final String streamKey;

        private volatile RecordId lastRecordId;

        private Sinks.Many<String> wakeups;

        private Disposable drainSubscription;

        private Disposable streamSubscription;

        private TableLoop(EventTable table) {
            this.table = table;
            this.streamKey = "stream:" + table.eventTable();
        }

        private void start() {
            wakeups = Sinks.many().multicast().onBackpressureBuffer();
            drainSubscription = wakeups.asFlux()
                    .concatMap(signal -> drain(table, MAX_RECORDS_PER_TICK)
                            .onErrorResume(error -> {
                                log.warn("[EVENT-CONSUMER] {} drain failed: {}",
                                        table.eventTable(), error.getMessage());
                                return Mono.empty();
                            }))
                    .subscribe();
            readStreamLoop();
            log.info("[EVENT-CONSUMER] {} loop started, stream={}", table.eventTable(), streamKey);
        }

        private void stop() {
            if (streamSubscription != null) {
                streamSubscription.dispose();
                streamSubscription = null;
            }
            if (drainSubscription != null) {
                drainSubscription.dispose();
                drainSubscription = null;
            }
            if (wakeups != null) {
                wakeups.tryEmitComplete();
                wakeups = null;
            }
        }

        private void wakeup(String signal) {
            Sinks.Many<String> sink = wakeups;
            if (sink != null) {
                sink.tryEmitNext(signal);
            }
        }

        private void readStreamLoop() {
            if (!running) {
                return;
            }
            streamSubscription = readStreamOnce()
                    .onErrorResume(error -> {
                        log.warn("[EVENT-CONSUMER] {} stream read failed: {}",
                                table.eventTable(), error.getMessage());
                        return Mono.delay(Duration.ofSeconds(1)).then();
                    })
                    .subscribe(ignored -> {
                    }, error -> log.warn("[EVENT-CONSUMER] {} stream subscribe failed: {}",
                            table.eventTable(), error.getMessage()),
                            () -> {
                                if (running) {
                                    readStreamLoop();
                                }
                            });
        }

        private Mono<Void> readStreamOnce() {
            StreamOffset<String> offset = lastRecordId == null
                    ? StreamOffset.latest(streamKey)
                    : StreamOffset.create(streamKey, ReadOffset.from(lastRecordId));
            return redisTemplate.opsForStream()
                    .read(StreamReadOptions.empty().block(STREAM_BLOCK).count(STREAM_COUNT), offset)
                    .doOnNext(record -> lastRecordId = record.getId())
                    .concatMap(record -> {
                        wakeup("stream");
                        return Mono.empty();
                    })
                    .then();
        }
    }
}
