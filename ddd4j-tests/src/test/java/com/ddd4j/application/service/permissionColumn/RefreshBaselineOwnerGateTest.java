package com.ddd4j.application.service.permissionColumn;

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
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.context.MessageSource;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.ReactiveSecurityContextHolder;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import reactor.core.publisher.Mono;

import java.util.List;
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class RefreshBaselineOwnerGateTest {

    private OwnerRoleChecker ownerRoleChecker;
    private ColumnInventoryScanner scanner;
    private PermissionColumnRuleApplicationService service;
    private MessageSource messageSource;

    @BeforeEach
    void wireMocks() {
        ownerRoleChecker = mock(OwnerRoleChecker.class);
        scanner = mock(ColumnInventoryScanner.class);
        messageSource = mock(MessageSource.class);
        when(messageSource.getMessage(any(), any(), any())).thenAnswer(invocation -> {
            Object[] args = invocation.getArgument(1);
            return "Column permission inventory refreshed: View " + args[0] + ", Command " + args[1];
        });
        service = new PermissionColumnRuleApplicationService(
                mock(PermissionColumnRuleDomainRepository.class),
                mock(PermissionColumnRuleDomainFactory.class),
                mock(DeletePermissionColumnRuleDomainService.class),
                mock(RestorePermissionColumnRuleDomainService.class),
                mock(WipePermissionColumnRuleDomainService.class),
                mock(PermissionColumnRuleRepository.class),
                mock(ReactiveRedisCacheHelper.class),
                mock(ScanBaseline.class),
                mock(com.ddd4j.application.service.permissionColumn.RuleSubjectFingerprint.class),
                ownerRoleChecker,
                scanner,
                mock(ColumnConsoleScopeGuard.class),
                new ObjectMapper(),
                messageSource);
    }

    @Test
    void unauthenticatedShouldDeny() {
        AccessDeniedException ex = assertThrows(AccessDeniedException.class,
                () -> service.refreshBaseline(Locale.ENGLISH).block());
        assertEquals("No authenticated user", ex.getMessage());
        verify(scanner, never()).refreshExclusive();
    }

    @Test
    void nonOwnerShouldDeny() {
        when(ownerRoleChecker.hasOwnerRole(any())).thenReturn(Mono.just(false));
        AccessDeniedException ex = assertThrows(AccessDeniedException.class,
                () -> withSecurityContext(service.refreshBaseline(Locale.ENGLISH)));
        assertTrue(ex.getMessage().contains("owner"), "message should mention owner: " + ex.getMessage());
        verify(scanner, never()).refreshExclusive();
    }

    @Test
    void ownerShouldCallScanner() {
        ScanBaseline.ScanResult stubResult = ScanBaseline.ScanResult.empty();
        when(ownerRoleChecker.hasOwnerRole(any())).thenReturn(Mono.just(true));
        when(scanner.refreshExclusive()).thenReturn(Mono.just(stubResult));

        String result = withSecurityContext(service.refreshBaseline(Locale.ENGLISH));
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
