package com.ddd4j.application.service.role;

import com.ddd4j.infrastructure.persistence.entity.SysRoleEntity;
import com.ddd4j.infrastructure.persistence.entity.SysUserRoleEntity;
import com.ddd4j.infrastructure.persistence.r2dbc.SysRoleRepository;
import com.ddd4j.infrastructure.persistence.r2dbc.SysUserRepository;
import com.ddd4j.infrastructure.persistence.r2dbc.SysUserRoleRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

import java.util.List;

/**
 * 启动时自检：检测孤立 owner 角色（owner 角色下没有任何启用用户）并记录 ERROR。
 *
 * <p>检查逻辑：
 * <ol>
 *   <li>查找所有活跃的 owner 角色（ownerStatus=true, deleteStatus=false）</li>
 *   <li>对每个 owner 角色：
 *     <ul>
 *       <li>查找该角色的所有活跃用户关联</li>
 *       <li>提取用户 ID</li>
 *       <li>统计这些用户中启用的数量（lockStatus=false, deleteStatus=false）</li>
 *       <li>如果 == 0 → 记录 ERROR</li>
 *     </ul>
 *   </li>
 *   <li>不抛异常，不阻止启动（fail-open）</li>
 * </ol>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class OwnerRoleSelfCheck {

    private final SysRoleRepository sysRoleRepository;
    private final SysUserRoleRepository sysUserRoleRepository;
    private final SysUserRepository sysUserRepository;

    @EventListener(ApplicationReadyEvent.class)
    public void checkAfterStartup() {
        Schedulers.boundedElastic().schedule(() -> {
            try {
                checkOwnerRoles().block();
            } catch (Exception e) {
                log.error("Owner role self-check failed, skipping (fail-open)", e);
            }
        });
    }

    Mono<Void> checkOwnerRoles() {
        return sysRoleRepository.findByOwnerStatusTrueAndDeleteStatusFalse()
                .flatMap(this::checkSingleOwnerRole)
                .then();
    }

    private Mono<Void> checkSingleOwnerRole(SysRoleEntity ownerRole) {
        Long roleId = ownerRole.getId();
        String roleName = ownerRole.getRoleName();

        return sysUserRoleRepository.findByRoleIdInAndDeleteStatusFalse(List.of(roleId))
                .map(SysUserRoleEntity::getUserId)
                .distinct()
                .collectList()
                .flatMap(userIds -> {
                    if (userIds.isEmpty()) {
                        log.error("Owner role {} (id={}) has no user assignments", roleName, roleId);
                        return Mono.empty();
                    }

                    return sysUserRepository.countByLockStatusFalseAndDeleteStatusFalseAndIdIn(userIds)
                            .flatMap(enabledUserCount -> {
                                if (enabledUserCount == 0) {
                                    log.error("Owner role {} (id={}) has {} assigned users but none are enabled",
                                            roleName, roleId, userIds.size());
                                }
                                return Mono.empty();
                            });
                });
    }
}
