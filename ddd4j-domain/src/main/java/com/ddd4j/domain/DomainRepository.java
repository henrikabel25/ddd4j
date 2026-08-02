package com.ddd4j.domain;

import reactor.core.publisher.Mono;

public interface DomainRepository<T extends AggregateRootId<?>, E extends AbstractDomainMask> {

    Mono<E> load(T aggregateRootId);

    Mono<Long> save(E aggregateRoot);
}
