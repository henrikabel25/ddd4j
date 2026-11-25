package com.ddd4j.application.service.role;

import com.ddd4j.domain.role.exception.LastOwnerProtectionException;
import com.ddd4j.infrastructure.persistence.entity.SysRoleEntity;
import com.ddd4j.infrastructure.persistence.entity.SysUserRoleEntity;
import com.ddd4j.infrastructure.persistence.r2dbc.SysRoleRepository;
import com.ddd4j.infrastructure.persistence.r2dbc.SysUserRepository;
import com.ddd4j.infrastructure.persistence.r2dbc.SysUserRoleRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;

import java.util.List;

/**
 * 最后 owner 保护守卫：防止删除最后一个 owner 角色，或移除所有 owner 角色下的启用用户。
 *
 * <p>检查逻辑：
 * <ol>
 *   <li>加载被删除的角色，过滤出 owner 角色</li>
 *   <li>如果没有 owner 角色被删除 → 安全，返回 empty</li>
 *   <li>统计当前活跃的 owner 角色总数</li>
 *   <li>统计被删除的 owner 角色数</li>
 *   <li>如果剩余 == 0 → 抛 {@link LastOwnerProtectionException}</li>
 *   <li>如果剩余 > 0，获取它们的 ID</li>
 *   <li>查找这些 owner 角色的所有用户关联</li>
 *   <li>提取不同的用户 ID</li>
 *   <li>统计这些用户中启用的数量</li>
 *   <li>如果 == 0 → 抛 {@link LastOwnerProtectionException}</li>
 *   <li>否则 → 安全</li>
 * </ol>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class OwnerRoleGuard {

    private final SysRoleRepository sysRoleRepository;
    private final SysUserRoleRepository sysUserRoleRepository;
    private final SysUserRepository sysUserRepository;

    /**
     * 检查删除指定角色 id 列表是否会违反最后 owner 保护。
     *
     * @param roleIdsBeingRemoved 被删除的角色 id 列表
     * @return Mono.empty() 如果操作安全，或 Mono.error(LastOwnerProtectionException) 如果会移除最后 owner 保护
     */
    public Mono<Void> guard(List<Long> roleIdsBeingRemoved) {
        if (roleIdsBeingRemoved == null || roleIdsBeingRemoved.isEmpty()) {
            return Mono.empty();
        }

        return sysRoleRepository.findAllById(roleIdsBeingRemoved)
                .filter(role -> Boolean.TRUE.equals(role.getOwnerStatus()) && Boolean.FALSE.equals(role.getDeleteStatus()))
                .map(SysRoleEntity::getId)
                .collectList()
                .flatMap(ownerRoleIdsBeingRemoved -> {
                    if (ownerRoleIdsBeingRemoved.isEmpty()) {
                        return Mono.empty();
                    }

                    return checkOwnerProtection(ownerRoleIdsBeingRemoved);
                });
    }

    private Mono<Void> checkOwnerProtection(List<Long> ownerRoleIdsBeingRemoved) {
        return sysRoleRepository.countByOwnerStatusTrueAndDeleteStatusFalse()
                .flatMap(totalOwnerRoles -> {
                    long remainingOwnerRoles = totalOwnerRoles - ownerRoleIdsBeingRemoved.size();

                    if (remainingOwnerRoles == 0) {
                        log.warn("最后 owner 保护：尝试删除所有 {} 个 owner 角色，拒绝操作", totalOwnerRoles);
                        return Mono.error(new LastOwnerProtectionException());
                    }

                    return sysRoleRepository.findByOwnerStatusTrueAndDeleteStatusFalse()
                            .map(SysRoleEntity::getId)
                            .filter(id -> !ownerRoleIdsBeingRemoved.contains(id))
                            .collectList()
                            .flatMap(remainingOwnerRoleIds -> {
                                if (remainingOwnerRoleIds.isEmpty()) {
                                    return Mono.error(new LastOwnerProtectionException());
                                }

                                return sysUserRoleRepository.findByRoleIdInAndDeleteStatusFalse(remainingOwnerRoleIds)
                                        .map(SysUserRoleEntity::getUserId)
                                        .distinct()
                                        .collectList()
                                        .flatMap(userIds -> {
                                            if (userIds.isEmpty()) {
                                                log.warn("最后 owner 保护：剩余 {} 个 owner 角色没有任何用户关联，拒绝操作",
                                                        remainingOwnerRoleIds.size());
                                                return Mono.error(new LastOwnerProtectionException());
                                            }

                                            return sysUserRepository.countByLockStatusFalseAndDeleteStatusFalseAndIdIn(userIds)
                                                    .flatMap(enabledUserCount -> {
                                                        if (enabledUserCount == 0) {
                                                            log.warn("最后 owner 保护：剩余 {} 个 owner 角色的所有 {} 个用户均被禁用，拒绝操作",
                                                                    remainingOwnerRoleIds.size(), userIds.size());
                                                            return Mono.error(new LastOwnerProtectionException());
                                                        }

                                                        log.debug("最后 owner 保护检查通过：剩余 {} 个 owner 角色，{} 个启用用户",
                                                                remainingOwnerRoleIds.size(), enabledUserCount);
                                                        return Mono.empty();
                                                    });
                                        });
                            });
                });
    }
}
