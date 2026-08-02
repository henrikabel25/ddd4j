package com.ddd4j.domain.permissionRow;

import reactor.core.publisher.Mono;

import java.util.List;

public interface RestorePermissionRowDomainService {

    Mono<Void> restoreByIds(List<Long> ids);

}
