package com.springddd.infrastructure.persistence.r2dbc;

import com.springddd.infrastructure.persistence.entity.PermissionRowEntity;
import org.springframework.data.repository.reactive.ReactiveCrudRepository;
import reactor.core.publisher.Flux;

public interface PermissionRowRepository extends ReactiveCrudRepository<PermissionRowEntity, Long> {

    Flux<PermissionRowEntity> findByRoleIdAndDeleteStatus(Long roleId, Boolean deleteStatus);
}
