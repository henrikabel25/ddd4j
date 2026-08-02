package com.ddd4j.infrastructure.persistence.r2dbc;

import com.ddd4j.infrastructure.persistence.entity.SysUserEntity;
import org.springframework.data.repository.reactive.ReactiveCrudRepository;

public interface SysUserRepository extends ReactiveCrudRepository<SysUserEntity, Long> {
}
