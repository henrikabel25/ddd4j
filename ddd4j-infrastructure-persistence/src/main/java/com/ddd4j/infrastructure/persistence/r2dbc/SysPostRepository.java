package com.ddd4j.infrastructure.persistence.r2dbc;

import com.ddd4j.infrastructure.persistence.entity.SysPostEntity;
import org.springframework.data.repository.reactive.ReactiveCrudRepository;

public interface SysPostRepository extends ReactiveCrudRepository<SysPostEntity, Long> {
}
