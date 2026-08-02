package com.ddd4j.domain.gen;

import reactor.core.publisher.Mono;

import java.util.List;

public interface DeleteGenColumnBindDomainService {

    Mono<Void> deleteByIds(List<Long> ids);
}
