package com.springddd.domain.permissionRow;

import reactor.core.publisher.Mono;

import java.util.List;

public interface RestorePermissionRowDomainService {

    Mono<Void> restoreByIds(List<Long> ids);

}
