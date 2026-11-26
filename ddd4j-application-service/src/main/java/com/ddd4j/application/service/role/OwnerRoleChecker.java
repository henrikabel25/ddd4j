package com.ddd4j.application.service.role;

import com.ddd4j.infrastructure.persistence.entity.SysUserRoleEntity;
import com.ddd4j.infrastructure.persistence.r2dbc.SysRoleRepository;
import com.ddd4j.infrastructure.persistence.r2dbc.SysUserRoleRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;

import java.util.List;

@Component
@RequiredArgsConstructor
public class OwnerRoleChecker {

    private final SysUserRoleRepository sysUserRoleRepository;
    private final SysRoleRepository sysRoleRepository;

    public Mono<Boolean> hasOwnerRole(Long userId) {
        if (userId == null) {
            return Mono.just(false);
        }

        return sysUserRoleRepository.findByUserIdAndDeleteStatusFalse(userId)
                .map(SysUserRoleEntity::getRoleId)
                .distinct()
                .collectList()
                .flatMap(roleIds -> {
                    if (roleIds.isEmpty()) {
                        return Mono.just(false);
                    }
                    return sysRoleRepository.countByIdInAndOwnerStatusTrueAndDeleteStatusFalse(roleIds)
                            .map(count -> count > 0);
                });
    }
}
