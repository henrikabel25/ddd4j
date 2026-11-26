package com.ddd4j.infrastructure.persistence.r2dbc;

import com.ddd4j.infrastructure.persistence.entity.PermissionColumnRuleEntity;
import org.springframework.data.r2dbc.repository.Query;
import org.springframework.data.repository.reactive.ReactiveCrudRepository;
import reactor.core.publisher.Flux;

import java.util.List;

public interface PermissionColumnRuleRepository extends ReactiveCrudRepository<PermissionColumnRuleEntity, Long> {

    Flux<PermissionColumnRuleEntity> findByMenuIdAndDeleteStatus(Long menuId, Boolean deleteStatus);

    Flux<PermissionColumnRuleEntity> findByTargetClassAndDeleteStatus(String targetClass, Boolean deleteStatus);

    @Query("select id from permission_column where target_class = :targetClass and action = :action"
            + " and delete_status = 0 for update")
    Flux<Long> lockIdsByTargetClassAndAction(String targetClass, String action);

    Flux<PermissionColumnRuleEntity> findByMenuIdIn(List<Long> menuIds);

    Flux<PermissionColumnRuleEntity> findByMenuIdInAndDeleteStatus(List<Long> menuIds, Boolean deleteStatus);
}
