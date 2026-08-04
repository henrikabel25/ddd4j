package com.ddd4j.domain.role;

import reactor.core.publisher.Mono;

import java.util.List;

public interface DeleteSysRoleByIdDomainService {

    Mono<Void> deleteByIds(List<Long> ids);
}
