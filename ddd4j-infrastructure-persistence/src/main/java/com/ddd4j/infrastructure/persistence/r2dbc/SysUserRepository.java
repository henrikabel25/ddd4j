package com.ddd4j.infrastructure.persistence.r2dbc;

import com.ddd4j.infrastructure.persistence.entity.SysUserEntity;
import org.springframework.data.repository.reactive.ReactiveCrudRepository;

import reactor.core.publisher.Mono;

import java.util.List;

public interface SysUserRepository extends ReactiveCrudRepository<SysUserEntity, Long> {

    Mono<Long> countByLockStatusFalseAndDeleteStatusFalseAndIdIn(List<Long> userIds);
}
