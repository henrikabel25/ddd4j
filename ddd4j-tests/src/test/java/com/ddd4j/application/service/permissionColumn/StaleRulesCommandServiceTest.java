package com.ddd4j.application.service.permissionColumn;

import com.ddd4j.domain.auth.AuthUser;
import com.ddd4j.domain.auth.ReactiveSecurityUtils;
import com.ddd4j.domain.permissionColumn.exception.PermissionColumnTargetClassInvalidException;
import com.ddd4j.domain.user.UserId;
import com.ddd4j.infrastructure.persistence.entity.PermissionColumnRuleEntity;
import com.ddd4j.infrastructure.persistence.r2dbc.PermissionColumnRuleRepository;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

import java.util.Set;

class StaleRulesApplicationServiceTest {

    @Test
    void deleteStaleRulesShouldDeleteWhenClassIsStale() {
        PermissionColumnRuleRepository repository = Mockito.mock(PermissionColumnRuleRepository.class);
        ScanBaseline scanBaseline = Mockito.mock(ScanBaseline.class);
        StaleRulesApplicationService service = new StaleRulesApplicationService(repository, scanBaseline);

        PermissionColumnRuleEntity rule = new PermissionColumnRuleEntity();
        rule.setId(1L);
        rule.setTargetClass("com.example.StaleView");

        AuthUser mockUser = new AuthUser();
        mockUser.setUserId(new UserId(1L));
        mockUser.setUsername("admin");

        Mockito.when(scanBaseline.knownClassNames()).thenReturn(Set.of());
        Mockito.when(repository.findByTargetClassAndDeleteStatus("com.example.StaleView", false))
                .thenReturn(Flux.just(rule));
        Mockito.when(repository.delete(rule)).thenReturn(Mono.empty());

        try (MockedStatic<ReactiveSecurityUtils> mocked = Mockito.mockStatic(ReactiveSecurityUtils.class)) {
            mocked.when(ReactiveSecurityUtils::getCurrentUser).thenReturn(Mono.just(mockUser));

            StepVerifier.create(service.deleteStaleRules("com.example.StaleView"))
                    .verifyComplete();
        }
    }

    @Test
    void deleteStaleRulesShouldRejectWhenClassIsValid() {
        PermissionColumnRuleRepository repository = Mockito.mock(PermissionColumnRuleRepository.class);
        ScanBaseline scanBaseline = Mockito.mock(ScanBaseline.class);
        StaleRulesApplicationService service = new StaleRulesApplicationService(repository, scanBaseline);

        AuthUser mockUser = new AuthUser();
        mockUser.setUserId(new UserId(1L));
        mockUser.setUsername("admin");

        Mockito.when(scanBaseline.knownClassNames()).thenReturn(Set.of("com.example.ValidView"));

        try (MockedStatic<ReactiveSecurityUtils> mocked = Mockito.mockStatic(ReactiveSecurityUtils.class)) {
            mocked.when(ReactiveSecurityUtils::getCurrentUser).thenReturn(Mono.just(mockUser));

            StepVerifier.create(service.deleteStaleRules("com.example.ValidView"))
                    .expectError(PermissionColumnTargetClassInvalidException.class)
                    .verify();
        }
    }

    @Test
    void migrateStaleRulesShouldMigrateWhenOldIsStaleAndNewIsValid() {
        PermissionColumnRuleRepository repository = Mockito.mock(PermissionColumnRuleRepository.class);
        ScanBaseline scanBaseline = Mockito.mock(ScanBaseline.class);
        StaleRulesApplicationService service = new StaleRulesApplicationService(repository, scanBaseline);

        PermissionColumnRuleEntity oldRule = new PermissionColumnRuleEntity();
        oldRule.setId(1L);
        oldRule.setTargetClass("com.example.OldStaleView");

        AuthUser mockUser = new AuthUser();
        mockUser.setUserId(new UserId(1L));
        mockUser.setUsername("admin");

        Mockito.when(scanBaseline.knownClassNames()).thenReturn(Set.of("com.example.NewValidView"));
        Mockito.when(repository.findByTargetClassAndDeleteStatus("com.example.OldStaleView", false))
                .thenReturn(Flux.just(oldRule));

        PermissionColumnRuleEntity updatedRule = new PermissionColumnRuleEntity();
        updatedRule.setId(1L);
        updatedRule.setTargetClass("com.example.NewValidView");
        Mockito.when(repository.save(oldRule)).thenReturn(Mono.just(updatedRule));

        try (MockedStatic<ReactiveSecurityUtils> mocked = Mockito.mockStatic(ReactiveSecurityUtils.class)) {
            mocked.when(ReactiveSecurityUtils::getCurrentUser).thenReturn(Mono.just(mockUser));

            StepVerifier.create(service.migrateStaleRules("com.example.OldStaleView", "com.example.NewValidView"))
                    .verifyComplete();
        }
    }

    @Test
    void migrateStaleRulesShouldRejectWhenOldClassIsValid() {
        PermissionColumnRuleRepository repository = Mockito.mock(PermissionColumnRuleRepository.class);
        ScanBaseline scanBaseline = Mockito.mock(ScanBaseline.class);
        StaleRulesApplicationService service = new StaleRulesApplicationService(repository, scanBaseline);

        AuthUser mockUser = new AuthUser();
        mockUser.setUserId(new UserId(1L));
        mockUser.setUsername("admin");

        Mockito.when(scanBaseline.knownClassNames()).thenReturn(Set.of("com.example.OldValidView", "com.example.NewValidView"));

        try (MockedStatic<ReactiveSecurityUtils> mocked = Mockito.mockStatic(ReactiveSecurityUtils.class)) {
            mocked.when(ReactiveSecurityUtils::getCurrentUser).thenReturn(Mono.just(mockUser));

            StepVerifier.create(service.migrateStaleRules("com.example.OldValidView", "com.example.NewValidView"))
                    .expectError(PermissionColumnTargetClassInvalidException.class)
                    .verify();
        }
    }

    @Test
    void migrateStaleRulesShouldRejectWhenNewClassIsStale() {
        PermissionColumnRuleRepository repository = Mockito.mock(PermissionColumnRuleRepository.class);
        ScanBaseline scanBaseline = Mockito.mock(ScanBaseline.class);
        StaleRulesApplicationService service = new StaleRulesApplicationService(repository, scanBaseline);

        AuthUser mockUser = new AuthUser();
        mockUser.setUserId(new UserId(1L));
        mockUser.setUsername("admin");

        Mockito.when(scanBaseline.knownClassNames()).thenReturn(Set.of());

        try (MockedStatic<ReactiveSecurityUtils> mocked = Mockito.mockStatic(ReactiveSecurityUtils.class)) {
            mocked.when(ReactiveSecurityUtils::getCurrentUser).thenReturn(Mono.just(mockUser));

            StepVerifier.create(service.migrateStaleRules("com.example.OldStaleView", "com.example.NewStaleView"))
                    .expectError(PermissionColumnTargetClassInvalidException.class)
                    .verify();
        }
    }
}
