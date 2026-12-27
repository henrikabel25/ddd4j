package com.ddd4j.domain.event;

import reactor.core.publisher.Mono;

public interface EventCacheEvictor {

    Mono<Void> evict(String businessTable);
}
