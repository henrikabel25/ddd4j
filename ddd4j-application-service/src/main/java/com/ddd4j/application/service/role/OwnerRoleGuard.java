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

@Slf4j
@Component
@RequiredArgsConstructor
public class OwnerRoleGuard {

    private final SysRoleRepository sysRoleRepository;
    private final SysUserRoleRepository sysUserRoleRepository;
    private final SysUserRepository sysUserRepository;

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
