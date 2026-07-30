package com.springddd.domain.permissionRow;

import reactor.core.publisher.Mono;

import java.util.List;

public interface DeletePermissionRowDomainService {

    Mono<Void> deleteByIds(List<Long> ids);

}