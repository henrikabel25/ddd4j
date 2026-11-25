package com.ddd4j.domain.testUser;

import reactor.core.publisher.Mono;

import java.util.List;

public interface DeleteTestUserDomainService {

    Mono<Void> deleteByIds(List<Long> ids);

}