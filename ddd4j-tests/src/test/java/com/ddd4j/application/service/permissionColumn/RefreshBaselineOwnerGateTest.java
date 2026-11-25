package com.ddd4j.application.service.permissionColumn;

import com.ddd4j.application.service.menu.MenuIdRequestFilter;
import com.ddd4j.application.service.permissionMenu.MenuScopeValidator;
import com.ddd4j.application.service.role.OwnerRoleChecker;
import com.ddd4j.domain.auth.AuthUser;
import com.ddd4j.domain.permissionColumn.DeletePermissionColumnRuleDomainService;
import com.ddd4j.domain.permissionColumn.PermissionColumnRuleDomainFactory;
import com.ddd4j.domain.permissionColumn.PermissionColumnRuleDomainRepository;
import com.ddd4j.domain.permissionColumn.RestorePermissionColumnRuleDomainService;
import com.ddd4j.domain.permissionColumn.WipePermissionColumnRuleDomainService;
import com.ddd4j.domain.user.UserId;
import com.ddd4j.infrastructure.cache.util.ReactiveRedisCacheHelper;
import com.ddd4j.infrastructure.persistence.r2dbc.PermissionColumnRuleRepository;
import com.ddd4j.infrastructure.persistence.r2dbc.SysMenuRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.ReactiveSecurityContextHolder;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import reactor.core.publisher.Mono;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 「刷新数据清单」（D24，序号 13）：owner 专属 + 单例加锁重扫。
 * 三条不能退让的口径：
 * <ol>
 *   <li>未登录 → {@link AccessDeniedException}（与 {@code saveByRole} 的 D21① 同口径）</li>
 *   <li>非 owner → {@link AccessDeniedException}（双重校验：按钮码把入口，服务端再判一次）</li>
 *   <li>owner → 调 {@link ColumnInventoryScanner#refreshExclusive()} 一次，返回结果</li>
 * </ol>
 */
class RefreshBaselineOwnerGateTest {

    private OwnerRoleChecker ownerRoleChecker;
    private ColumnInventoryScanner scanner;
    private PermissionColumnRuleCommandService service;

    @BeforeEach
    void wireMocks() {
        ownerRoleChecker = mock(OwnerRoleChecker.class);
        scanner = mock(ColumnInventoryScanner.class);
        service = new PermissionColumnRuleCommandService(
                mock(PermissionColumnRuleDomainRepository.class),
                mock(PermissionColumnRuleDomainFactory.class),
                mock(DeletePermissionColumnRuleDomainService.class),
                mock(RestorePermissionColumnRuleDomainService.class),
                mock(WipePermissionColumnRuleDomainService.class),
                mock(PermissionColumnRuleRepository.class),
                mock(ReactiveRedisCacheHelper.class),
                mock(ScanBaseline.class),
                mock(com.ddd4j.application.service.permissionColumn.RuleSubjectFingerprint.class),
                mock(MenuScopeValidator.class),
                ownerRoleChecker,
                mock(SysMenuRepository.class),
                scanner);
    }

    @Test
    void unauthenticatedShouldDeny() {
        AccessDeniedException ex = assertThrows(AccessDeniedException.class,
                () -> service.refreshBaseline().block());
        assertEquals("No authenticated user", ex.getMessage());
        verify(scanner, never()).refreshExclusive();
    }

    @Test
    void nonOwnerShouldDeny() {
        when(ownerRoleChecker.hasOwnerRole(any())).thenReturn(Mono.just(false));
        AccessDeniedException ex = assertThrows(AccessDeniedException.class,
                () -> withSecurityContext(service.refreshBaseline()));
        assertTrue(ex.getMessage().contains("owner"), "message should mention owner: " + ex.getMessage());
        verify(scanner, never()).refreshExclusive();
    }

    @Test
    void ownerShouldCallScanner() {
        ScanBaseline.ScanResult stubResult = ScanBaseline.ScanResult.empty();
        when(ownerRoleChecker.hasOwnerRole(any())).thenReturn(Mono.just(true));
        when(scanner.refreshExclusive()).thenReturn(Mono.just(stubResult));

        String result = withSecurityContext(service.refreshBaseline());
        assertTrue(result.contains("View 0"), "result should mention view count: " + result);
        verify(scanner).refreshExclusive();
    }

    private <T> T withSecurityContext(Mono<T> mono) {
        AuthUser testUser = new AuthUser();
        testUser.setUserId(new UserId(1L));
        testUser.setUsername("test");
        testUser.setLockStatus(false);
        testUser.setRoles(List.of("admin"));
        testUser.setPermissions(List.of());
        testUser.setMenuIds(List.of());
        UsernamePasswordAuthenticationToken authentication = new UsernamePasswordAuthenticationToken(
                testUser, null, testUser.getAuthorities());
        SecurityContext securityContext = SecurityContextHolder.createEmptyContext();
        securityContext.setAuthentication(authentication);
        return mono.contextWrite(ReactiveSecurityContextHolder.withSecurityContext(Mono.just(securityContext))).block();
    }
}
