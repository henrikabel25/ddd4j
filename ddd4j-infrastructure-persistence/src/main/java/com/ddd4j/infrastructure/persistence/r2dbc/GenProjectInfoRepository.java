package com.ddd4j.infrastructure.persistence.r2dbc;

import com.ddd4j.infrastructure.persistence.entity.GenProjectInfoEntity;
import org.springframework.data.repository.reactive.ReactiveCrudRepository;

public interface GenProjectInfoRepository extends ReactiveCrudRepository<GenProjectInfoEntity, Long> {
}
