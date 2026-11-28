package com.ddd4j.application.service.permissionColumn;

import com.ddd4j.application.service.permissionMenu.MenuScopeValidator;
import com.ddd4j.application.service.role.OwnerRoleChecker;
import com.ddd4j.domain.auth.AuthUser;
import com.ddd4j.domain.menu.exception.MenuPermissionDeniedException;
import com.ddd4j.domain.user.UserId;
import com.ddd4j.infrastructure.persistence.entity.SysMenuEntity;
import com.ddd4j.infrastructure.persistence.r2dbc.SysMenuRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.ReactiveSecurityContextHolder;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ColumnConsoleScopeGuardTest {

    private static final String VIEW = "com.ddd4j.application.service.user.dto.SysUserView";

    private ScanBaseline scanBaseline;

    private SysMenuRepository sysMenuRepository;

    private MenuScopeValidator menuScopeValidator;

    private OwnerRoleChecker ownerRoleChecker;

    private ColumnScopeResolver columnScopeResolver;

    private ColumnConsoleScopeGuard guard;

    @BeforeEach
    void wireMocks() {
        scanBaseline = mock(ScanBaseline.class);
        sysMenuRepository = mock(SysMenuRepository.class);
        menuScopeValidator = mock(MenuScopeValidator.class);
        ownerRoleChecker = mock(OwnerRoleChecker.class);
        columnScopeResolver = mock(ColumnScopeResolver.class);
        guard = new ColumnConsoleScopeGuard(scanBaseline, sysMenuRepository, menuScopeValidator,
                ownerRoleChecker, columnScopeResolver);

        ScannedClass userView = new ScannedClass(VIEW, ScannedClass.Source.VIEW,
                List.of("id", "username", "phone", "nickname"), Set.of("username"), Set.of("id"),
                Set.of("/sys/user"));
        when(scanBaseline.current()).thenReturn(new ScanBaseline.ScanResult(
                Map.of(VIEW, userView), Map.of(), 0L, 0L));
        when(scanBaseline.scanned(VIEW)).thenReturn(Optional.of(userView));
        SysMenuEntity userPage = new SysMenuEntity();
        userPage.setId(100L);
        userPage.setComponent("/sys/user/index");
        when(sysMenuRepository.findByMenuTypeAndDeleteStatus(2, false)).thenReturn(Flux.just(userPage));
    }

    @Test
    void accessibleClassesShouldMatchMenuComponentWithIndexSuffix() {
        when(menuScopeValidator.authorizedMenuIdsForCurrentUser(anyCollection())).thenReturn(Mono.just(Set.of(100L)));

        Set<String> classes = guard.accessibleClasses().block();

        assertTrue(classes.contains(VIEW), "controller path /sys/user 应匹配菜单组件 /sys/user/index");
        guard.requireClassAccess(VIEW).block();
    }

    @Test
    void ungrantedPageShouldDenyClassAccess() {
        when(menuScopeValidator.authorizedMenuIdsForCurrentUser(anyCollection())).thenReturn(Mono.just(Set.of()));

        assertTrue(guard.accessibleClasses().block().isEmpty());
        assertEquals(1207, assertThrows(MenuPermissionDeniedException.class,
                () -> guard.requireClassAccess(VIEW).block()).getCode());
    }

    @Test
    void visibleFieldsShouldRemoveOwnHiddenFields() {
        AuthUser user = new AuthUser();
        user.setUserId(new UserId(1L));
        user.setUsername("colcfg");
        user.setRoles(List.of("colcfg"));
        user.setPermissions(List.of());
        ColumnScopeResolver.UserSubjects subjects = new ColumnScopeResolver.UserSubjects(1L, "colcfg",
                List.of(9L), List.of("colcfg"), 5L, List.of(), List.of(), false);
        when(columnScopeResolver.loadSubjects(1L)).thenReturn(Mono.just(subjects));
        when(columnScopeResolver.resolveRead(subjects, Set.of(VIEW)))
                .thenReturn(Mono.just(ColumnScope.of(Map.of(VIEW, Set.of("phone", "nickname")))));

        Set<String> visible = withSecurityContext(guard.visibleFields(VIEW), user);

        assertEquals(Set.of("id", "username"), visible);
        assertEquals(Set.of("phone", "nickname"), guard.hiddenFields(VIEW, visible));
    }

    @Test
    void anonymousShouldNotBeOwner() {
        assertFalse(Boolean.TRUE.equals(guard.isOwner().block()));
    }

    private <T> T withSecurityContext(Mono<T> mono, AuthUser user) {
        UsernamePasswordAuthenticationToken authentication = new UsernamePasswordAuthenticationToken(
                user, null, user.getAuthorities());
        SecurityContext securityContext = SecurityContextHolder.createEmptyContext();
        securityContext.setAuthentication(authentication);
        return mono.contextWrite(ReactiveSecurityContextHolder.withSecurityContext(Mono.just(securityContext))).block();
    }
}