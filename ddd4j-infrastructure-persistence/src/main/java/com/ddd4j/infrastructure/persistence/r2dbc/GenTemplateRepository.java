package com.ddd4j.infrastructure.persistence.r2dbc;

import com.ddd4j.infrastructure.persistence.entity.GenTemplateEntity;
import org.springframework.data.repository.reactive.ReactiveCrudRepository;

public interface GenTemplateRepository extends ReactiveCrudRepository<GenTemplateEntity, Long> {
}
