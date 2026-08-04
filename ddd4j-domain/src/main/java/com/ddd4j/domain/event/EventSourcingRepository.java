package com.ddd4j.domain.event;

import com.ddd4j.domain.AggregateRootId;
import reactor.core.publisher.Mono;
public interface EventSourcingRepository<ID extends AggregateRootId<?>, E extends EventSourcingAggregateRoot> {
    Mono<E> load(ID aggregateRootId);
    Mono<Void> save(E aggregateRoot);
}
