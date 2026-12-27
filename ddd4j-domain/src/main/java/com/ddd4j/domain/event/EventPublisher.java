package com.ddd4j.domain.event;

import reactor.core.publisher.Mono;

public interface EventPublisher {

    Mono<Void> publish(String eventTable, long recordId, long eventId);

    Mono<Void> publishPending(String eventTable);
}
