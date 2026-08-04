package com.ddd4j.domain.user;

import reactor.core.publisher.Mono;

import java.util.List;

public interface WipeSysUserPostByIdsDomainService {

    Mono<Void> wipeByIds(List<Long> ids);
}
