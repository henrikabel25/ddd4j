package com.ddd4j.infrastructure.persistence.r2dbc;

import com.ddd4j.infrastructure.persistence.entity.SysUserRoleEntity;
import org.springframework.data.repository.reactive.ReactiveCrudRepository;

public interface SysUserRoleRepository extends ReactiveCrudRepository<SysUserRoleEntity, Long> {
}
