package com.ddd4j.infrastructure.publisher.event;

import com.ddd4j.domain.datasource.DataSourceRoute;
import com.ddd4j.domain.event.EventPublisher;
import com.ddd4j.domain.event.RecordStore;
import com.ddd4j.domain.event.SyncRecord;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.connection.RedisStreamCommands.XAddOptions;
import org.springframework.data.redis.core.ReactiveRedisTemplate;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;

@Slf4j
@Component
@RequiredArgsConstructor
public class RedisStreamEventPublisher implements EventPublisher {

    public static final String STREAM_PREFIX = "stream:";

    public static final long MAX_LENGTH = 10_000L;

    private static final Duration REPUBLISH_PUBLISHED_AFTER = Duration.ofSeconds(30);

    private static final Duration REPUBLISH_RECEIVED_AFTER = Duration.ofMinutes(10);

    private static final int BATCH_LIMIT = 100;

    private final ReactiveRedisTemplate<String, String> redisTemplate;

    private final RecordStore recordStore;

    public static String streamKey(String eventTable) {
        return STREAM_PREFIX + eventTable;
    }

    @Override
    public Mono<Void> publish(String eventTable, long recordId, long eventId) {
        Map<String, String> fields = new LinkedHashMap<>();
        fields.put("recordId", String.valueOf(recordId));
        fields.put("eventId", String.valueOf(eventId));
        fields.put("eventTable", eventTable);
        return Mono.defer(() -> redisTemplate.opsForStream()
                        .add(streamKey(eventTable), fields,
                                XAddOptions.maxlen(MAX_LENGTH).approximateTrimming(true)))
                .then();
    }

    @Override
    public Mono<Void> publishPending(String eventTable) {
        return DataSourceRoute.write(recordStore.hasBlockedRecords(eventTable)
                .onErrorResume(error -> {
                    log.warn("[EVENT-PUBLISHER] {} blocked check failed: {}",
                            eventTable, error.getMessage());
                    return Mono.just(true);
                })
                .flatMap(blocked -> {
                    if (blocked) {
                        return Mono.empty();
                    }
                    return recordStore.findPendingForPublish(eventTable,
                                    REPUBLISH_PUBLISHED_AFTER,
                                    REPUBLISH_RECEIVED_AFTER,
                                    BATCH_LIMIT)
                            .concatMap(record -> publishOne(eventTable, record))
                            .then();
                }));
    }

    private Mono<Void> publishOne(String eventTable, SyncRecord record) {
        return publish(eventTable, record.id(), record.eventId())
                .then(recordStore.markPublished(record.id(), record.status()))
                .doOnNext(updated -> {
                    if (!updated) {
                        log.debug("[EVENT-PUBLISHER] {} record id={} state changed, publish skipped",
                                eventTable, record.id());
                    }
                })
                .then()
                .onErrorResume(error -> {
                    log.warn("[EVENT-PUBLISHER] {} record id={} publish failed: {}",
                            eventTable, record.id(), error.getMessage());
                    return Mono.empty();
                });
    }
}
