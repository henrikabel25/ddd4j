package com.ddd4j.domain.gen;

import reactor.core.publisher.Mono;

import java.util.List;

public interface WipeGenColumnsByIdsDomainService {

    Mono<Void> wipeByIds(List<Long> ids);
}
