package com.springddd.domain.permissionRow;

import reactor.core.publisher.Mono;

import java.util.List;

public interface WipePermissionRowDomainService {

    Mono<Void> wipeByIds(List<Long> ids);

}