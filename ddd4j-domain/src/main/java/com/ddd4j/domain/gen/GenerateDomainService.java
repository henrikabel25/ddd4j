package com.ddd4j.domain.gen;

import reactor.core.publisher.Mono;

public interface GenerateDomainService {

    Mono<Void> generate(String tableName);
}
