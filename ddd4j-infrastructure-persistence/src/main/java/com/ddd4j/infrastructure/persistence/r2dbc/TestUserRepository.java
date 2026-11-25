package com.ddd4j.infrastructure.persistence.r2dbc;

import com.ddd4j.infrastructure.persistence.entity.TestUserEntity;
import org.springframework.data.repository.reactive.ReactiveCrudRepository;

public interface TestUserRepository extends ReactiveCrudRepository<TestUserEntity, Long>{
}
