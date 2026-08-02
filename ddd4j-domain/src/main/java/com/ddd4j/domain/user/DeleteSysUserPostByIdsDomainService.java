package com.ddd4j.domain.user;

import reactor.core.publisher.Mono;

import java.util.List;

public interface DeleteSysUserPostByIdsDomainService {

    Mono<Void> deleteByIds(List<Long> ids);
}
