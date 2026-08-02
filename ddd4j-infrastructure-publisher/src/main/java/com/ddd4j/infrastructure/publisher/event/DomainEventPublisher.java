package com.ddd4j.infrastructure.publisher.event;

import com.ddd4j.domain.event.DomainEvent;
import reactor.core.publisher.Mono;

import java.util.List;

public interface DomainEventPublisher {

    default Mono<Void> publish(DomainEvent event) {
        return publish(List.of(event));
    }

    Mono<Void> publish(List<DomainEvent> events);
}
