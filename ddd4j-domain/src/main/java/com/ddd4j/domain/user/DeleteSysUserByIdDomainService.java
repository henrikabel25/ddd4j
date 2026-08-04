package com.ddd4j.domain.user;

import reactor.core.publisher.Mono;

import java.util.List;

public interface DeleteSysUserByIdDomainService {

    Mono<Void> deleteByIds(List<Long> ids);
}
