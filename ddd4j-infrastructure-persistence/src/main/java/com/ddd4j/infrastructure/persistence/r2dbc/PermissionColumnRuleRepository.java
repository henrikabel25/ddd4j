package com.ddd4j.infrastructure.persistence.r2dbc;

import com.ddd4j.infrastructure.persistence.entity.PermissionColumnRuleEntity;
import org.springframework.data.repository.reactive.ReactiveCrudRepository;
import reactor.core.publisher.Flux;

import java.util.List;

public interface PermissionColumnRuleRepository extends ReactiveCrudRepository<PermissionColumnRuleEntity, Long> {

    Flux<PermissionColumnRuleEntity> findByMenuIdAndDeleteStatus(Long menuId, Boolean deleteStatus);

    /**
     * 按 (页面, 实体组) 取规则行：D15 的"按 (页面, 组) 全量替换"与版本戳比对的口径面
     * （索引 {@code idx_permission_column_page_group(menu_id, entity_group)} 即为其准备）。
     */
    Flux<PermissionColumnRuleEntity> findByMenuIdAndEntityGroupAndDeleteStatus(Long menuId, String entityGroup,
                                                                              Boolean deleteStatus);

    Flux<PermissionColumnRuleEntity> findByMenuIdIn(List<Long> menuIds);

    Flux<PermissionColumnRuleEntity> findByMenuIdInAndDeleteStatus(List<Long> menuIds, Boolean deleteStatus);
}
