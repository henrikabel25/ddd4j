package com.ddd4j.domain.role;

import reactor.core.publisher.Mono;

import java.util.List;

public interface RestoreSysRoleByIdDomainService {

    Mono<Void> restoreByIds(List<Long> ids);
}
