package com.ddd4j.infrastructure.persistence.r2dbc;

import com.ddd4j.infrastructure.persistence.entity.PermissionScopeEntity;
import org.springframework.data.repository.reactive.ReactiveCrudRepository;
import reactor.core.publisher.Flux;

import java.util.Collection;

public interface PermissionScopeRepository extends ReactiveCrudRepository<PermissionScopeEntity, Long> {

    Flux<PermissionScopeEntity> findByRoleIdInAndTargetClassAndDeleteStatus(
            Collection<Long> roleIds, String targetClass, Boolean deleteStatus);

    Flux<PermissionScopeEntity> findByRoleIdInAndDeleteStatus(
            Collection<Long> roleIds, Boolean deleteStatus);
}
