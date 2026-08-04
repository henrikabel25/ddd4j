package com.ddd4j.domain.permissionColumn;

import reactor.core.publisher.Mono;

import java.util.List;

public interface RestorePermissionColumnRuleDomainService {

    Mono<Void> restoreByIds(List<Long> ids);

}
