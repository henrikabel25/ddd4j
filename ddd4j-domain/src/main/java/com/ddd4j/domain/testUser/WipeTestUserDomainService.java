package com.ddd4j.domain.testUser;

import reactor.core.publisher.Mono;

import java.util.List;

public interface WipeTestUserDomainService {

    Mono<Void> wipeByIds(List<Long> ids);

}