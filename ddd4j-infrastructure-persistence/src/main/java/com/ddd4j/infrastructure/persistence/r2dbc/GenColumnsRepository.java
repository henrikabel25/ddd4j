package com.ddd4j.infrastructure.persistence.r2dbc;

import com.ddd4j.infrastructure.persistence.entity.GenColumnsEntity;
import org.springframework.data.repository.reactive.ReactiveCrudRepository;

public interface GenColumnsRepository extends ReactiveCrudRepository<GenColumnsEntity, Long> {
}
