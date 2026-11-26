package com.ddd4j.infrastructure.persistence.r2dbc;

import com.ddd4j.infrastructure.persistence.entity.SysUserRoleEntity;
import org.springframework.data.repository.reactive.ReactiveCrudRepository;

import reactor.core.publisher.Flux;

import java.util.List;

public interface SysUserRoleRepository extends ReactiveCrudRepository<SysUserRoleEntity, Long> {

    Flux<SysUserRoleEntity> findByRoleIdInAndDeleteStatusFalse(List<Long> roleIds);

    Flux<SysUserRoleEntity> findByUserIdAndDeleteStatusFalse(Long userId);
}
