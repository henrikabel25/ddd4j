package com.ddd4j.infrastructure.persistence.r2dbc;

import com.ddd4j.infrastructure.persistence.entity.SysDictItemEntity;
import org.springframework.data.repository.reactive.ReactiveCrudRepository;

public interface SysDictItemRepository extends ReactiveCrudRepository<SysDictItemEntity, Long> {
}
