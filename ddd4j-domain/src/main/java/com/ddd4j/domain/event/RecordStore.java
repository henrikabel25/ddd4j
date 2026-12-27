package com.ddd4j.domain.event;

import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.time.Duration;

public interface RecordStore {

    Mono<Void> append(String eventTable, long eventId);

    Flux<SyncRecord> findOldestUnconfirmed(String eventTable);

    Flux<SyncRecord> findPendingForPublish(String eventTable, Duration publishedTimeout,
                                           Duration receivedTimeout, int limit);

    Mono<Boolean> markPublished(long recordId, int expectedStatus);

    Mono<Boolean> markReceived(long recordId);

    Mono<Boolean> markConfirmed(long recordId);

    Mono<Boolean> markFailed(long recordId, String lastError, int maxRetryCount);

    Mono<Boolean> markUpdateZeroRows(long recordId, String lastError);

    Mono<Boolean> hasBlockedRecords(String eventTable);
}
