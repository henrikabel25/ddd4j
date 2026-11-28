package com.ddd4j.application.service.permissionColumn;

import com.ddd4j.application.service.permissionColumn.dto.StaleRulesView;
import com.ddd4j.infrastructure.persistence.entity.PermissionColumnRuleEntity;
import com.ddd4j.infrastructure.persistence.r2dbc.PermissionColumnRuleRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

import java.util.List;
import java.util.Set;

class StaleRulesQueryServiceTest {

    private PermissionColumnRuleRepository repository;
    private ScanBaseline scanBaseline;
    private ColumnConsoleScopeGuard consoleScopeGuard;
    private StaleRulesQueryService service;

    @BeforeEach
    void setUp() {
        repository = Mockito.mock(PermissionColumnRuleRepository.class);
        scanBaseline = Mockito.mock(ScanBaseline.class);
        consoleScopeGuard = Mockito.mock(ColumnConsoleScopeGuard.class);
        Mockito.when(consoleScopeGuard.isOwner()).thenReturn(Mono.just(true));
        service = new StaleRulesQueryService(repository, scanBaseline, consoleScopeGuard);
    }

    @Test
    void nonOwnerShouldGetNoStaleRules() {
        Mockito.when(consoleScopeGuard.isOwner()).thenReturn(Mono.just(false));

        StepVerifier.create(service.queryStaleRules())
                .assertNext(result -> org.junit.jupiter.api.Assertions.assertTrue(result.isEmpty()))
                .verifyComplete();
        Mockito.verify(repository, Mockito.never()).findAll();
    }

    @Test
    void queryStaleRulesShouldReturnOnlyStaleClasses() {
        // Setup: one valid class, one stale class
        PermissionColumnRuleEntity validRule = new PermissionColumnRuleEntity();
        validRule.setTargetClass("com.example.ValidView");
        validRule.setDeleteStatus(false);

        PermissionColumnRuleEntity staleRule = new PermissionColumnRuleEntity();
        staleRule.setTargetClass("com.example.StaleView");
        staleRule.setDeleteStatus(false);

        Mockito.when(repository.findAll()).thenReturn(Flux.just(validRule, staleRule));
        // Mock findStaleClasses to return only the stale class
        Mockito.when(scanBaseline.findStaleClasses(java.util.List.of("com.example.ValidView", "com.example.StaleView")))
                .thenReturn(Set.of("com.example.StaleView"));

        StepVerifier.create(service.queryStaleRules())
                .assertNext(result -> {
                    org.junit.jupiter.api.Assertions.assertEquals(1, result.size());
                    org.junit.jupiter.api.Assertions.assertEquals("com.example.StaleView", result.get(0).getTargetClass());
                })
                .verifyComplete();
    }

    @Test
    void queryStaleRulesWithEmptyDatabaseShouldReturnEmptyList() {
        Mockito.when(repository.findAll()).thenReturn(Flux.empty());
        Mockito.when(scanBaseline.findStaleClasses(java.util.List.of())).thenReturn(Set.of());

        StepVerifier.create(service.queryStaleRules())
                .assertNext(result -> org.junit.jupiter.api.Assertions.assertTrue(result.isEmpty()))
                .verifyComplete();
    }

    @Test
    void queryStaleRulesWithAllStaleShouldReturnAll() {
        PermissionColumnRuleEntity staleRule1 = new PermissionColumnRuleEntity();
        staleRule1.setTargetClass("com.example.StaleView1");
        staleRule1.setDeleteStatus(false);

        PermissionColumnRuleEntity staleRule2 = new PermissionColumnRuleEntity();
        staleRule2.setTargetClass("com.example.StaleView2");
        staleRule2.setDeleteStatus(false);

        Mockito.when(repository.findAll()).thenReturn(Flux.just(staleRule1, staleRule2));
        Mockito.when(scanBaseline.findStaleClasses(java.util.List.of("com.example.StaleView1", "com.example.StaleView2")))
                .thenReturn(Set.of("com.example.StaleView1", "com.example.StaleView2"));

        StepVerifier.create(service.queryStaleRules())
                .assertNext(result -> org.junit.jupiter.api.Assertions.assertEquals(2, result.size()))
                .verifyComplete();
    }

    @Test
    void queryStaleRulesShouldFilterDeletedRules() {
        PermissionColumnRuleEntity deletedRule = new PermissionColumnRuleEntity();
        deletedRule.setTargetClass("com.example.DeletedView");
        deletedRule.setDeleteStatus(true);

        Mockito.when(repository.findAll()).thenReturn(Flux.just(deletedRule));
        // Since the rule is deleted, it gets filtered out before findStaleClasses is called
        Mockito.when(scanBaseline.findStaleClasses(java.util.List.of())).thenReturn(Set.of());

        StepVerifier.create(service.queryStaleRules())
                .assertNext(result -> org.junit.jupiter.api.Assertions.assertTrue(result.isEmpty()))
                .verifyComplete();
    }
}
