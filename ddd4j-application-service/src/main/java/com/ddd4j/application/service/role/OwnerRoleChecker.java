package com.ddd4j.application.service.role;

import com.ddd4j.application.service.common.WriteLookupQuerySupport;
import com.ddd4j.domain.datasource.DataSourceRoute;
import com.ddd4j.domain.role.SysRoleDomain;
import com.ddd4j.domain.role.SysRoleDomainRepository;
import com.ddd4j.domain.user.SysUserRoleDomain;
import com.ddd4j.domain.user.SysUserRoleDomainRepository;
import com.ddd4j.infrastructure.persistence.entity.SysUserRoleEntity;
import com.ddd4j.infrastructure.persistence.r2dbc.SysRoleRepository;
import com.ddd4j.infrastructure.persistence.r2dbc.SysUserRoleRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

@Component
@RequiredArgsConstructor
public class OwnerRoleChecker {

    private final SysUserRoleRepository sysUserRoleRepository;
    private final SysRoleRepository sysRoleRepository;

    @Autowired(required = false)
    private SysUserRoleDomainRepository sysUserRoleDomainRepository;

    @Autowired(required = false)
    private SysRoleDomainRepository sysRoleDomainRepository;

    @Autowired(required = false)
    private WriteLookupQuerySupport writeLookupQuerySupport;

    public Mono<Boolean> hasOwnerRole(Long userId) {
        if (userId == null) {
            return Mono.just(false);
        }
        return Mono.deferContextual(context -> DataSourceRoute.isWrite(context)
                ? hasOwnerRoleFromEvents(userId)
                : hasOwnerRoleFromRead(userId));
    }

    private Mono<Boolean> hasOwnerRoleFromRead(Long userId) {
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

    private Mono<Boolean> hasOwnerRoleFromEvents(Long userId) {
        if (sysUserRoleDomainRepository == null || sysRoleDomainRepository == null) {
            return Mono.just(false);
        }
        if (writeLookupQuerySupport == null) {
            return Mono.error(new IllegalStateException("Owner role lookup support is unavailable"));
        }
        return writeLookupQuerySupport.userRolesByUser(userId)
                .flatMap(links -> {
                    Set<Long> roleIds = links.stream()
                            .filter(link -> link.getUserId() != null && userId.equals(link.getUserId().value()))
                            .filter(link -> !Boolean.TRUE.equals(link.getDeleteStatus()))
                            .filter(link -> link.getRoleId() != null && link.getRoleId().value() != null)
                            .map(link -> link.getRoleId().value())
                            .collect(Collectors.toSet());
                    if (roleIds.isEmpty()) {
                        return Mono.just(false);
                    }
                    return writeLookupQuerySupport.rolesByIds(roleIds)
                            .map(roles -> roles.stream()
                                    .filter(role -> role.getRoleId() != null
                                            && roleIds.contains(role.getRoleId().value()))
                                    .filter(role -> !Boolean.TRUE.equals(role.getDeleteStatus()))
                                    .anyMatch(role -> role.getRoleBasicInfo() != null
                                            && Boolean.TRUE.equals(role.getRoleBasicInfo().roleOwner())));
                });
    }
}
