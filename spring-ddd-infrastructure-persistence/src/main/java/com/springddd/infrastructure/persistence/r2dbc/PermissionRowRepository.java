package com.springddd.infrastructure.persistence.r2dbc;

import com.springddd.infrastructure.persistence.entity.PermissionRowEntity;
import org.springframework.data.repository.reactive.ReactiveCrudRepository;
import reactor.core.publisher.Flux;

import java.util.Collection;
import java.util.List;

public interface PermissionRowRepository extends ReactiveCrudRepository<PermissionRowEntity, Long> {

    Flux<PermissionRowEntity> findByRoleIdAndDeleteStatus(Long roleId, Boolean deleteStatus);

    Flux<PermissionRowEntity> findByRoleIdInAndMenuIdAndDeleteStatus(Collection<Long> roleIds, Long menuId, Boolean deleteStatus);

    Flux<PermissionRowEntity> findByRoleIdInAndDeleteStatus(Collection<Long> roleIds, Boolean deleteStatus);

    Flux<PermissionRowEntity> findByRoleIdIn(List<Long> roleIds);

    Flux<PermissionRowEntity> findByMenuIdIn(List<Long> menuIds);

    Flux<PermissionRowEntity> findByMenuIdInAndDeleteStatus(List<Long> menuIds, Boolean deleteStatus);
}
