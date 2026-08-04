package com.ddd4j.domain.gen;

import reactor.core.publisher.Mono;

public interface WipeGenDataDomainService {

    Mono<Void> wipe();
}
