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
