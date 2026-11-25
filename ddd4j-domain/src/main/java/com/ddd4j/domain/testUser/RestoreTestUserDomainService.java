package com.ddd4j.domain.testUser;

import reactor.core.publisher.Mono;

import java.util.List;

public interface RestoreTestUserDomainService {

    Mono<Void> restoreByIds(List<Long> ids);

}
