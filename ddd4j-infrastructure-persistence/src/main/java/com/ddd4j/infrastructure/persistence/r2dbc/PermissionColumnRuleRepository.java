package com.ddd4j.infrastructure.persistence.r2dbc;

import com.ddd4j.infrastructure.persistence.entity.PermissionColumnRuleEntity;
import org.springframework.data.repository.reactive.ReactiveCrudRepository;
import reactor.core.publisher.Flux;

import java.util.List;

public interface PermissionColumnRuleRepository extends ReactiveCrudRepository<PermissionColumnRuleEntity, Long> {

    Flux<PermissionColumnRuleEntity> findByMenuIdAndDeleteStatus(Long menuId, Boolean deleteStatus);

    Flux<PermissionColumnRuleEntity> findByMenuIdIn(List<Long> menuIds);

    Flux<PermissionColumnRuleEntity> findByMenuIdInAndDeleteStatus(List<Long> menuIds, Boolean deleteStatus);
}
