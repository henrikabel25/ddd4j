package com.ddd4j.application.service.role;

import com.ddd4j.domain.role.exception.LastOwnerProtectionException;
import com.ddd4j.infrastructure.persistence.entity.SysRoleEntity;
import com.ddd4j.infrastructure.persistence.entity.SysUserEntity;
import com.ddd4j.infrastructure.persistence.entity.SysUserRoleEntity;
import com.ddd4j.infrastructure.persistence.r2dbc.SysRoleRepository;
import com.ddd4j.infrastructure.persistence.r2dbc.SysUserRepository;
import com.ddd4j.infrastructure.persistence.r2dbc.SysUserRoleRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import reactor.core.publisher.Flux;
import reactor.test.StepVerifier;

import java.util.List;

import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class OwnerRoleGuardUserInvalidationTest {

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
    @DisplayName("失效最后一个启用 owner 用户时应拒绝")
    void shouldRejectWhenInvalidatingSoleEnabledOwnerUser() {
        SysRoleEntity ownerRole = createRole(1L);
        when(sysRoleRepository.findByOwnerStatusTrueAndDeleteStatusFalse()).thenReturn(Flux.just(ownerRole));
        when(sysUserRoleRepository.findByRoleIdInAndDeleteStatusFalse(anyList()))
                .thenReturn(Flux.just(createUserRole(1L, 100L, 1L)));
        when(sysUserRepository.findAllById(org.mockito.ArgumentMatchers.<Iterable<Long>>any()))
                .thenReturn(Flux.just(createUser(100L, false, false)));

        StepVerifier.create(ownerRoleGuard.guardUserInvalidation(List.of(100L)))
                .expectError(LastOwnerProtectionException.class)
                .verify();
    }

    @Test
    @DisplayName("失效已锁定的 owner 用户且仍有其他启用 owner 用户时应允许")
    void shouldAllowWhenAnotherEnabledOwnerUserRemains() {
        SysRoleEntity ownerRole = createRole(1L);
        when(sysRoleRepository.findByOwnerStatusTrueAndDeleteStatusFalse()).thenReturn(Flux.just(ownerRole));
        when(sysUserRoleRepository.findByRoleIdInAndDeleteStatusFalse(anyList()))
                .thenReturn(Flux.just(createUserRole(1L, 100L, 1L), createUserRole(2L, 101L, 1L)));
        when(sysUserRepository.findAllById(org.mockito.ArgumentMatchers.<Iterable<Long>>any()))
                .thenReturn(Flux.just(createUser(100L, true, false), createUser(101L, false, false)));

        StepVerifier.create(ownerRoleGuard.guardUserInvalidation(List.of(100L)))
                .verifyComplete();
    }

    private SysRoleEntity createRole(Long id) {
        SysRoleEntity role = new SysRoleEntity();
        role.setId(id);
        role.setRoleName("admin");
        role.setOwnerStatus(true);
        role.setDeleteStatus(false);
        return role;
    }

    private SysUserRoleEntity createUserRole(Long id, Long userId, Long roleId) {
        SysUserRoleEntity userRole = new SysUserRoleEntity();
        userRole.setId(id);
        userRole.setUserId(userId);
        userRole.setRoleId(roleId);
        userRole.setDeleteStatus(false);
        return userRole;
    }

    private SysUserEntity createUser(Long id, boolean locked, boolean deleted) {
        SysUserEntity user = new SysUserEntity();
        user.setId(id);
        user.setLockStatus(locked);
        user.setDeleteStatus(deleted);
        return user;
    }
}
