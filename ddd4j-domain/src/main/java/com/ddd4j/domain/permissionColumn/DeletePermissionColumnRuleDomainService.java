package com.ddd4j.domain.permissionColumn;

import reactor.core.publisher.Mono;

import java.util.List;

public interface DeletePermissionColumnRuleDomainService {

    Mono<Void> deleteByIds(List<Long> ids);

}
