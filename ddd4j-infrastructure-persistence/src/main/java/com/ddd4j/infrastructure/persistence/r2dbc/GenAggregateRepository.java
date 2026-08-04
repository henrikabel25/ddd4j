package com.ddd4j.infrastructure.persistence.r2dbc;

import com.ddd4j.infrastructure.persistence.entity.GenAggregateEntity;
import org.springframework.data.repository.reactive.ReactiveCrudRepository;

public interface GenAggregateRepository extends ReactiveCrudRepository<GenAggregateEntity, Long>{
}
