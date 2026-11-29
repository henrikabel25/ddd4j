package com.ddd4j.application.service.role;

import com.ddd4j.domain.role.exception.LastOwnerProtectionException;
import com.ddd4j.infrastructure.persistence.entity.SysRoleEntity;
import com.ddd4j.infrastructure.persistence.entity.SysUserRoleEntity;
import com.ddd4j.infrastructure.persistence.r2dbc.SysRoleRepository;
import com.ddd4j.infrastructure.persistence.r2dbc.SysUserRepository;
import com.ddd4j.infrastructure.persistence.r2dbc.SysUserRoleRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.MessageSource;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;

import java.util.List;
import java.util.Locale;

@Slf4j
@Component
@RequiredArgsConstructor
public class OwnerRoleGuard {

    private final SysRoleRepository sysRoleRepository;
    private final SysUserRoleRepository sysUserRoleRepository;
    private final SysUserRepository sysUserRepository;

    @Autowired(required = false)
    private MessageSource messageSource;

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
                        log.warn(message("log.role.lastOwner.all", totalOwnerRoles));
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
                                                log.warn(message("log.role.lastOwner.noUsers",
                                                        remainingOwnerRoleIds.size()));
                                                return Mono.error(new LastOwnerProtectionException());
                                            }

                                            return sysUserRepository.countByLockStatusFalseAndDeleteStatusFalseAndIdIn(userIds)
                                                    .flatMap(enabledUserCount -> {
                                                        if (enabledUserCount == 0) {
                                                            log.warn(message("log.role.lastOwner.allDisabled",
                                                                    remainingOwnerRoleIds.size(), userIds.size()));
                                                            return Mono.error(new LastOwnerProtectionException());
                                                        }

                                                        log.debug(message("log.role.lastOwner.passed",
                                                                remainingOwnerRoleIds.size(), enabledUserCount));
                                                        return Mono.empty();
                                                    });
                                        });
                            });
                });
    }

    private String message(String key, Object... args) {
        if (messageSource == null) {
            return key;
        }
        return messageSource.getMessage(key, args, (Locale) null);
    }
}
