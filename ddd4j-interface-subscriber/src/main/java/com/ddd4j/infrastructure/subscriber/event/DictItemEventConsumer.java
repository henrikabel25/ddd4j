package com.ddd4j.infrastructure.subscriber.event;

import com.ddd4j.domain.datasource.DataSourceRoute;
import com.ddd4j.domain.event.EventCacheEvictor;
import com.ddd4j.domain.event.EventTable;
import com.ddd4j.domain.event.RecordStore;
import com.ddd4j.domain.event.SyncRecord;
import com.ddd4j.infrastructure.persistence.r2dbc.event.EventSysDictItemRepository;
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

@Slf4j
@Component
@RequiredArgsConstructor
public class DictItemEventConsumer implements SmartLifecycle {

    private static final EventTable TABLE = EventTable.SYS_DICT_ITEM;

    private static final String STREAM_KEY = "stream:" + TABLE.eventTable();

    private static final Duration POLL_INTERVAL = Duration.ofSeconds(1);

    private static final Duration STREAM_BLOCK = Duration.ofSeconds(2);

    private static final int STREAM_COUNT = 32;

    private static final int MAX_RECORDS_PER_TICK = 100;

    private static final int MAX_RETRY_COUNT = 3;

    private static final int LAST_ERROR_MAX_LENGTH = 1000;

    private final RecordStore recordStore;

    private final EventSysDictItemRepository eventSysDictItemRepository;

    private final SysDictItemProjectionApplier projectionApplier;

    private final EventCacheEvictor cacheEvictor;

    private final ReactiveRedisTemplate<String, String> redisTemplate;

    private volatile boolean running;

    private volatile RecordId lastRecordId;

    private Sinks.Many<String> wakeups;

    private Disposable drainSubscription;

    private Disposable pollSubscription;

    private Disposable streamSubscription;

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
        this.wakeups = Sinks.many().multicast().onBackpressureBuffer();
        this.drainSubscription = wakeups.asFlux()
                .concatMap(signal -> drain(MAX_RECORDS_PER_TICK)
                        .onErrorResume(error -> {
                            log.warn("[EVENT-CONSUMER] {} drain failed: {}",
                                    TABLE.eventTable(), error.getMessage());
                            return Mono.empty();
                        }))
                .subscribe();
        this.pollSubscription = Flux.interval(POLL_INTERVAL, Schedulers.boundedElastic())
                .subscribe(tick -> wakeups.tryEmitNext("poll"));
        readStreamLoop();
        log.info("[EVENT-CONSUMER] {} loop started, stream={}",
                TABLE.eventTable(), STREAM_KEY);
    }

    @Override
    public void stop() {
        running = false;
        if (pollSubscription != null) {
            pollSubscription.dispose();
            pollSubscription = null;
        }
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
        log.info("[EVENT-CONSUMER] {} loop stopped", TABLE.eventTable());
    }

    @Override
    public boolean isRunning() {
        return running;
    }

    private void readStreamLoop() {
        if (!running) {
            return;
        }
        this.streamSubscription = readStreamOnce()
                .onErrorResume(error -> {
                    log.warn("[EVENT-CONSUMER] {} stream read failed: {}",
                            TABLE.eventTable(), error.getMessage());
                    return Mono.delay(Duration.ofSeconds(1)).then();
                })
                .subscribe(ignored -> {
                }, error -> log.warn("[EVENT-CONSUMER] {} stream subscribe failed: {}",
                        TABLE.eventTable(), error.getMessage()),
                        () -> {
                            if (running) {
                                readStreamLoop();
                            }
                        });
    }

    private Mono<Void> readStreamOnce() {
        StreamOffset<String> offset = lastRecordId == null
                ? StreamOffset.latest(STREAM_KEY)
                : StreamOffset.create(STREAM_KEY, ReadOffset.from(lastRecordId));
        return redisTemplate.opsForStream()
                .read(StreamReadOptions.empty().block(STREAM_BLOCK).count(STREAM_COUNT), offset)
                .doOnNext(record -> lastRecordId = record.getId())
                .concatMap(record -> {
                    if (wakeups != null) {
                        wakeups.tryEmitNext("stream");
                    }
                    return Mono.empty();
                })
                .then();
    }

    private Mono<Void> drain(int remaining) {
        if (remaining <= 0) {
            return Mono.empty();
        }
        return DataSourceRoute.write(recordStore.findOldestUnconfirmed(TABLE.eventTable()).next()
                .flatMap(record -> handle(record).then(drain(remaining - 1))))
                .then();
    }

    private Mono<Void> handle(SyncRecord record) {
        if (record.status() == SyncRecord.STATUS_UNPUBLISHED) {
            return Mono.empty();
        }
        return recordStore.markReceived(record.id())
                .flatMap(received -> {
                    if (!received) {
                        return Mono.empty();
                    }
                    return eventSysDictItemRepository.findById(record.eventId())
                            .switchIfEmpty(Mono.error(new IllegalStateException(
                                    "event not found: " + TABLE.eventTable() + "#" + record.eventId())))
                            .flatMap(projectionApplier::apply)
                            .flatMap(result -> finish(record, result))
                            .onErrorResume(error -> failAndKeepRetry(record, error));
                });
    }

    private Mono<Void> finish(SyncRecord record, SysDictItemProjectionApplier.ApplyResult result) {
        return switch (result.type()) {
            case APPLIED, IGNORED -> confirm(record, result);
            case MISSING_ROW -> recordStore.markUpdateZeroRows(record.id(),
                            lastError("EVENT_ENTITY_NOT_FOUND", result.detail()))
                    .doOnNext(updated -> log.warn(
                            "[EVENT-CONSUMER] {} record id={} update zero rows event id={}, marked -2",
                            TABLE.eventTable(), record.id(), record.eventId()))
                    .then()
                    .onErrorResume(error -> logOnly(record, "mark -2", error));
            case UNSUPPORTED -> recordStore.markFailed(record.id(),
                            lastError("EVENT_ACTION_UNSUPPORTED", result.detail()), MAX_RETRY_COUNT)
                    .doOnNext(updated -> log.warn(
                            "[EVENT-CONSUMER] {} record id={} unsupported event type, retry counted",
                            TABLE.eventTable(), record.id()))
                    .then()
                    .onErrorResume(error -> logOnly(record, "mark failed", error));
            case INVALID_DATA -> recordStore.markFailed(record.id(),
                            lastError("SYNC_REPLAY_FAILED", result.detail()), MAX_RETRY_COUNT)
                    .doOnNext(updated -> log.warn(
                            "[EVENT-CONSUMER] {} record id={} invalid event data, retry counted",
                            TABLE.eventTable(), record.id()))
                    .then()
                    .onErrorResume(error -> logOnly(record, "mark failed", error));
        };
    }

    private Mono<Void> confirm(SyncRecord record, SysDictItemProjectionApplier.ApplyResult result) {
        return recordStore.markConfirmed(record.id())
                .flatMap(confirmed -> {
                    if (!confirmed) {
                        log.debug("[EVENT-CONSUMER] {} record id={} state changed before ack",
                                TABLE.eventTable(), record.id());
                        return Mono.empty();
                    }
                    log.info("[EVENT-CONSUMER] {} record id={} event id={} confirmed ({})",
                            TABLE.eventTable(), record.id(), record.eventId(), result.detail());
                    return cacheEvictor.evict(TABLE.businessTable())
                            .onErrorResume(error -> {
                                log.warn("[EVENT-CONSUMER] {} clear cache failed: {}",
                                        TABLE.eventTable(), error.getMessage());
                                return Mono.empty();
                            });
                });
    }

    private Mono<Void> failAndKeepRetry(SyncRecord record, Throwable error) {
        String message = lastError("SYNC_REPLAY_FAILED", error.getMessage());
        return recordStore.markFailed(record.id(), message, MAX_RETRY_COUNT)
                .doOnNext(updated -> log.warn(
                        "[EVENT-CONSUMER] {} record id={} apply failed: {}",
                        TABLE.eventTable(), record.id(), error.getMessage()))
                .then()
                .onErrorResume(markError -> logOnly(record, "mark failed", markError));
    }

    private Mono<Void> logOnly(SyncRecord record, String action, Throwable error) {
        log.warn("[EVENT-CONSUMER] {} record id={} {} failed: {}",
                TABLE.eventTable(), record.id(), action, error.getMessage());
        return Mono.empty();
    }

    private String lastError(String code, String detail) {
        String message = code + ": " + (detail == null ? "" : detail);
        return message.length() > LAST_ERROR_MAX_LENGTH
                ? message.substring(0, LAST_ERROR_MAX_LENGTH) : message;
    }
}
