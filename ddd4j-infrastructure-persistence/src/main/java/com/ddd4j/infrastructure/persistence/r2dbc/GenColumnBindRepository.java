package com.ddd4j.infrastructure.persistence.r2dbc;

import com.ddd4j.infrastructure.persistence.entity.GenColumnBindEntity;
import org.springframework.data.repository.reactive.ReactiveCrudRepository;

public interface GenColumnBindRepository extends ReactiveCrudRepository<GenColumnBindEntity, Long> {
}
