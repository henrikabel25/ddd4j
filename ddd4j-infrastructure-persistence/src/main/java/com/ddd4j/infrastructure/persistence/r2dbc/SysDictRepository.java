package com.ddd4j.infrastructure.persistence.r2dbc;

import com.ddd4j.infrastructure.persistence.entity.SysDictEntity;
import org.springframework.data.repository.reactive.ReactiveCrudRepository;

public interface SysDictRepository extends ReactiveCrudRepository<SysDictEntity, Long> {
}
