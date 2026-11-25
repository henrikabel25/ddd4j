package com.ddd4j.application.service.role;

import com.ddd4j.domain.role.exception.LastOwnerProtectionException;
import com.ddd4j.infrastructure.persistence.entity.SysRoleEntity;
import com.ddd4j.infrastructure.persistence.entity.SysUserRoleEntity;
import com.ddd4j.infrastructure.persistence.r2dbc.SysRoleRepository;
import com.ddd4j.infrastructure.persistence.r2dbc.SysUserRepository;
import com.ddd4j.infrastructure.persistence.r2dbc.SysUserRoleRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

import java.util.List;

import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class OwnerRoleGuardTest {

    private SysRoleRepository sysRoleRepository;
    private SysUserRoleRepository sysUserRoleRepository;
    private SysUserRepository sysUserRepository;
    private OwnerRoleGuard ownerRoleGuard;

    @BeforeEach
    void setUp() {
        sysRoleRepository = mock(SysRoleRepository.class);
        sysUserRoleRepository = mock(SysUserRoleRepository.class);
        sysUserRepository = mock(SysUserRepository.class);
        ownerRoleGuard = new OwnerRoleGuard(sysRoleRepository, sysUserRoleRepository, sysUserRepository);
    }

    @Test
    @DisplayName("空列表应允许操作")
    void shouldAllowWhenEmptyList() {
        StepVerifier.create(ownerRoleGuard.guard(List.of()))
                .verifyComplete();
    }

    @Test
    @DisplayName("删除非 owner 角色应允许")
    void shouldAllowWhenDeletingNonOwnerRoles() {
        SysRoleEntity nonOwnerRole = createRole(1L, "user", false);
        when(sysRoleRepository.findAllById(List.of(1L))).thenReturn(Flux.just(nonOwnerRole));

        StepVerifier.create(ownerRoleGuard.guard(List.of(1L)))
                .verifyComplete();
    }

    @Test
    @DisplayName("删除最后一个 owner 角色应拒绝")
    void shouldRejectWhenDeletingLastOwnerRole() {
        SysRoleEntity ownerRole = createRole(1L, "admin", true);
        when(sysRoleRepository.findAllById(List.of(1L))).thenReturn(Flux.just(ownerRole));
        when(sysRoleRepository.countByOwnerStatusTrueAndDeleteStatusFalse()).thenReturn(Mono.just(1L));

        StepVerifier.create(ownerRoleGuard.guard(List.of(1L)))
                .expectError(LastOwnerProtectionException.class)
                .verify();
    }

    @Test
    @DisplayName("删除 owner 角色但剩余 owner 角色有启用用户应允许")
    void shouldAllowWhenRemainingOwnerRolesHaveEnabledUsers() {
        SysRoleEntity ownerRole1 = createRole(1L, "admin1", true);
        SysRoleEntity ownerRole2 = createRole(2L, "admin2", true);
        when(sysRoleRepository.findAllById(List.of(1L))).thenReturn(Flux.just(ownerRole1));
        when(sysRoleRepository.countByOwnerStatusTrueAndDeleteStatusFalse()).thenReturn(Mono.just(2L));
        when(sysRoleRepository.findByOwnerStatusTrueAndDeleteStatusFalse()).thenReturn(Flux.just(ownerRole1, ownerRole2));

        SysUserRoleEntity userRole = createUserRole(100L, 2L);
        when(sysUserRoleRepository.findByRoleIdInAndDeleteStatusFalse(List.of(2L))).thenReturn(Flux.just(userRole));
        when(sysUserRepository.countByLockStatusFalseAndDeleteStatusFalseAndIdIn(List.of(100L))).thenReturn(Mono.just(1L));

        StepVerifier.create(ownerRoleGuard.guard(List.of(1L)))
                .verifyComplete();
    }

    @Test
    @DisplayName("删除 owner 角色但剩余 owner 角色无启用用户应拒绝")
    void shouldRejectWhenRemainingOwnerRolesHaveNoEnabledUsers() {
        SysRoleEntity ownerRole1 = createRole(1L, "admin1", true);
        SysRoleEntity ownerRole2 = createRole(2L, "admin2", true);
        when(sysRoleRepository.findAllById(List.of(1L))).thenReturn(Flux.just(ownerRole1));
        when(sysRoleRepository.countByOwnerStatusTrueAndDeleteStatusFalse()).thenReturn(Mono.just(2L));
        when(sysRoleRepository.findByOwnerStatusTrueAndDeleteStatusFalse()).thenReturn(Flux.just(ownerRole1, ownerRole2));

        SysUserRoleEntity userRole = createUserRole(100L, 2L);
        when(sysUserRoleRepository.findByRoleIdInAndDeleteStatusFalse(List.of(2L))).thenReturn(Flux.just(userRole));
        when(sysUserRepository.countByLockStatusFalseAndDeleteStatusFalseAndIdIn(List.of(100L))).thenReturn(Mono.just(0L));

        StepVerifier.create(ownerRoleGuard.guard(List.of(1L)))
                .expectError(LastOwnerProtectionException.class)
                .verify();
    }

    @Test
    @DisplayName("删除 owner 角色但剩余 owner 角色无任何用户应拒绝")
    void shouldRejectWhenRemainingOwnerRolesHaveNoUsers() {
        SysRoleEntity ownerRole1 = createRole(1L, "admin1", true);
        SysRoleEntity ownerRole2 = createRole(2L, "admin2", true);
        when(sysRoleRepository.findAllById(List.of(1L))).thenReturn(Flux.just(ownerRole1));
        when(sysRoleRepository.countByOwnerStatusTrueAndDeleteStatusFalse()).thenReturn(Mono.just(2L));
        when(sysRoleRepository.findByOwnerStatusTrueAndDeleteStatusFalse()).thenReturn(Flux.just(ownerRole1, ownerRole2));
        when(sysUserRoleRepository.findByRoleIdInAndDeleteStatusFalse(List.of(2L))).thenReturn(Flux.empty());

        StepVerifier.create(ownerRoleGuard.guard(List.of(1L)))
                .expectError(LastOwnerProtectionException.class)
                .verify();
    }

    private SysRoleEntity createRole(Long id, String name, boolean ownerStatus) {
        SysRoleEntity role = new SysRoleEntity();
        role.setId(id);
        role.setRoleName(name);
        role.setOwnerStatus(ownerStatus);
        role.setDeleteStatus(false);
        return role;
    }

    private SysUserRoleEntity createUserRole(Long userId, Long roleId) {
        SysUserRoleEntity userRole = new SysUserRoleEntity();
        userRole.setUserId(userId);
        userRole.setRoleId(roleId);
        userRole.setDeleteStatus(false);
        return userRole;
    }
}
