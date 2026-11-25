package com.ddd4j.application.service.role;

import com.ddd4j.infrastructure.persistence.entity.SysRoleEntity;
import com.ddd4j.infrastructure.persistence.entity.SysUserRoleEntity;
import com.ddd4j.infrastructure.persistence.r2dbc.SysRoleRepository;
import com.ddd4j.infrastructure.persistence.r2dbc.SysUserRoleRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

import java.util.List;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class OwnerRoleCheckerTest {

    private SysUserRoleRepository sysUserRoleRepository;
    private SysRoleRepository sysRoleRepository;
    private OwnerRoleChecker ownerRoleChecker;

    @BeforeEach
    void setUp() {
        sysUserRoleRepository = mock(SysUserRoleRepository.class);
        sysRoleRepository = mock(SysRoleRepository.class);
        ownerRoleChecker = new OwnerRoleChecker(sysUserRoleRepository, sysRoleRepository);
    }

    @Test
    @DisplayName("null userId 应返回 false")
    void shouldReturnFalseForNullUserId() {
        StepVerifier.create(ownerRoleChecker.hasOwnerRole(null))
                .expectNext(false)
                .verifyComplete();
    }

    @Test
    @DisplayName("用户无角色关联应返回 false")
    void shouldReturnFalseWhenUserHasNoRoles() {
        when(sysUserRoleRepository.findByUserIdAndDeleteStatusFalse(100L)).thenReturn(Flux.empty());

        StepVerifier.create(ownerRoleChecker.hasOwnerRole(100L))
                .expectNext(false)
                .verifyComplete();
    }

    @Test
    @DisplayName("用户角色非 owner 应返回 false")
    void shouldReturnFalseWhenUserRoleIsNotOwner() {
        SysUserRoleEntity userRole = createUserRole(100L, 1L);
        when(sysUserRoleRepository.findByUserIdAndDeleteStatusFalse(100L)).thenReturn(Flux.just(userRole));
        when(sysRoleRepository.countByIdInAndOwnerStatusTrueAndDeleteStatusFalse(List.of(1L)))
                .thenReturn(Mono.just(0L));

        StepVerifier.create(ownerRoleChecker.hasOwnerRole(100L))
                .expectNext(false)
                .verifyComplete();
    }

    @Test
    @DisplayName("用户有 owner 角色应返回 true")
    void shouldReturnTrueWhenUserHasOwnerRole() {
        SysUserRoleEntity userRole1 = createUserRole(100L, 1L);
        SysUserRoleEntity userRole2 = createUserRole(100L, 2L);
        when(sysUserRoleRepository.findByUserIdAndDeleteStatusFalse(100L))
                .thenReturn(Flux.just(userRole1, userRole2));
        when(sysRoleRepository.countByIdInAndOwnerStatusTrueAndDeleteStatusFalse(List.of(1L, 2L)))
                .thenReturn(Mono.just(1L));

        StepVerifier.create(ownerRoleChecker.hasOwnerRole(100L))
                .expectNext(true)
                .verifyComplete();
    }

    @Test
    @DisplayName("用户有多个 owner 角色应返回 true")
    void shouldReturnTrueWhenUserHasMultipleOwnerRoles() {
        SysUserRoleEntity userRole1 = createUserRole(100L, 1L);
        SysUserRoleEntity userRole2 = createUserRole(100L, 2L);
        when(sysUserRoleRepository.findByUserIdAndDeleteStatusFalse(100L))
                .thenReturn(Flux.just(userRole1, userRole2));
        when(sysRoleRepository.countByIdInAndOwnerStatusTrueAndDeleteStatusFalse(List.of(1L, 2L)))
                .thenReturn(Mono.just(2L));

        StepVerifier.create(ownerRoleChecker.hasOwnerRole(100L))
                .expectNext(true)
                .verifyComplete();
    }

    private SysUserRoleEntity createUserRole(Long userId, Long roleId) {
        SysUserRoleEntity userRole = new SysUserRoleEntity();
        userRole.setUserId(userId);
        userRole.setRoleId(roleId);
        userRole.setDeleteStatus(false);
        return userRole;
    }
}
