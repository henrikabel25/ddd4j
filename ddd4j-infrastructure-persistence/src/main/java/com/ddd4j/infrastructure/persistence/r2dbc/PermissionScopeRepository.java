package com.ddd4j.infrastructure.persistence.r2dbc;

import com.ddd4j.infrastructure.persistence.entity.PermissionScopeEntity;
import org.springframework.data.repository.reactive.ReactiveCrudRepository;
import reactor.core.publisher.Flux;

import java.util.Collection;

/**
 * 行范围仓储（序号 11 / F6）：按 (role_id, target_class) 坐标读写 permission_scope 表。
 * <p>与 {@code PermissionRowRepository} 分工：
 * <ul>
 *   <li>{@code PermissionRowRepository}：负责菜单维度的授权行（permission_row 表，221 行实测）</li>
 *   <li>{@code PermissionScopeRepository}：负责数据类维度的范围行（permission_scope 表，本期新增）</li>
 * </ul>
 */
public interface PermissionScopeRepository extends ReactiveCrudRepository<PermissionScopeEntity, Long> {

    /**
     * 按角色 ID 集合与数据类查询有效范围行（序号 11 核心查询方法）。
     *
     * @param roleIds      角色 ID 集合（来自当前用户的角色码转换）
     * @param targetClass  数据类全限定名（如 {@code com.ddd4j.application.service.user.dto.SysUserView}）
     * @param deleteStatus 逻辑删除标志（false = 未删除）
     * @return 匹配的范围行流
     */
    Flux<PermissionScopeEntity> findByRoleIdInAndTargetClassAndDeleteStatus(
            Collection<Long> roleIds, String targetClass, Boolean deleteStatus);

    /**
     * 按角色 ID 集合查询所有范围行（用于生效预览、迁移对照）。
     *
     * @param roleIds      角色 ID 集合
     * @param deleteStatus 逻辑删除标志（false = 未删除）
     * @return 匹配的范围行流
     */
    Flux<PermissionScopeEntity> findByRoleIdInAndDeleteStatus(
            Collection<Long> roleIds, Boolean deleteStatus);
}
