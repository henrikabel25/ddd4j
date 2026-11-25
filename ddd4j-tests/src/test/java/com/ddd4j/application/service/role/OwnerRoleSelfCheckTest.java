package com.ddd4j.application.service.role;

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

import static org.mockito.Mockito.*;

class OwnerRoleSelfCheckTest {

    private SysRoleRepository sysRoleRepository;
    private SysUserRoleRepository sysUserRoleRepository;
    private SysUserRepository sysUserRepository;
    private OwnerRoleSelfCheck selfCheck;

    @BeforeEach
    void setUp() {
        sysRoleRepository = mock(SysRoleRepository.class);
        sysUserRoleRepository = mock(SysUserRoleRepository.class);
        sysUserRepository = mock(SysUserRepository.class);
        selfCheck = new OwnerRoleSelfCheck(sysRoleRepository, sysUserRoleRepository, sysUserRepository);
    }

    @Test
    @DisplayName("无 owner 角色时不应查询用户关联")
    void shouldNotQueryUsersWhenNoOwnerRoles() {
        when(sysRoleRepository.findByOwnerStatusTrueAndDeleteStatusFalse()).thenReturn(Flux.empty());

        StepVerifier.create(selfCheck.checkOwnerRoles())
                .verifyComplete();

        verify(sysUserRoleRepository, never()).findByRoleIdInAndDeleteStatusFalse(anyList());
    }

    @Test
    @DisplayName("owner 角色有启用用户时应正常完成")
    void shouldCompleteWhenOwnerRoleHasEnabledUsers() {
        SysRoleEntity ownerRole = createRole(1L, "admin", true);
        when(sysRoleRepository.findByOwnerStatusTrueAndDeleteStatusFalse()).thenReturn(Flux.just(ownerRole));

        SysUserRoleEntity userRole = createUserRole(100L, 1L);
        when(sysUserRoleRepository.findByRoleIdInAndDeleteStatusFalse(List.of(1L))).thenReturn(Flux.just(userRole));
        when(sysUserRepository.countByLockStatusFalseAndDeleteStatusFalseAndIdIn(List.of(100L))).thenReturn(Mono.just(1L));

        StepVerifier.create(selfCheck.checkOwnerRoles())
                .verifyComplete();

        verify(sysUserRepository).countByLockStatusFalseAndDeleteStatusFalseAndIdIn(List.of(100L));
    }

    @Test
    @DisplayName("owner 角色无用户关联时应正常完成（不抛异常）")
    void shouldCompleteWhenOwnerRoleHasNoUsers() {
        SysRoleEntity ownerRole = createRole(1L, "admin", true);
        when(sysRoleRepository.findByOwnerStatusTrueAndDeleteStatusFalse()).thenReturn(Flux.just(ownerRole));
        when(sysUserRoleRepository.findByRoleIdInAndDeleteStatusFalse(List.of(1L))).thenReturn(Flux.empty());

        StepVerifier.create(selfCheck.checkOwnerRoles())
                .verifyComplete();

        verify(sysUserRepository, never()).countByLockStatusFalseAndDeleteStatusFalseAndIdIn(anyList());
    }

    @Test
    @DisplayName("owner 角色所有用户被禁用时应正常完成（不抛异常）")
    void shouldCompleteWhenAllUsersDisabled() {
        SysRoleEntity ownerRole = createRole(1L, "admin", true);
        when(sysRoleRepository.findByOwnerStatusTrueAndDeleteStatusFalse()).thenReturn(Flux.just(ownerRole));

        SysUserRoleEntity userRole = createUserRole(100L, 1L);
        when(sysUserRoleRepository.findByRoleIdInAndDeleteStatusFalse(List.of(1L))).thenReturn(Flux.just(userRole));
        when(sysUserRepository.countByLockStatusFalseAndDeleteStatusFalseAndIdIn(List.of(100L))).thenReturn(Mono.just(0L));

        StepVerifier.create(selfCheck.checkOwnerRoles())
                .verifyComplete();
    }

    @Test
    @DisplayName("仓储异常时 Mono 应传播错误（由 checkAfterStartup 捕获）")
    void shouldPropagateErrorFromRepository() {
        when(sysRoleRepository.findByOwnerStatusTrueAndDeleteStatusFalse())
                .thenReturn(Flux.error(new RuntimeException("DB connection failed")));

        StepVerifier.create(selfCheck.checkOwnerRoles())
                .expectError(RuntimeException.class)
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
