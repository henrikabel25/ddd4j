package com.ddd4j.application.service.permissionColumn;

import com.ddd4j.domain.permissionColumn.exception.PermissionColumnCriteriaLockedException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;
import org.mockito.Mockito;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ColumnCriteriaGuardTest {

    private ColumnScopeResolver columnScopeResolver;
    private ScanBaseline scanBaseline;
    private ColumnCriteriaGuard guard;

    public static class ProbeView {
        public Long id;
        public String username;
        public String phone;
        public Long deptId;
    }

    public static class UnscannedView {
        public String phone;
    }

    @BeforeEach
    void setUp() {
        columnScopeResolver = Mockito.mock(ColumnScopeResolver.class);
        scanBaseline = new ScanBaseline();
        scanBaseline.publish(new ScanBaseline.ScanResult(Map.of(
                        ProbeView.class.getName(), new ScannedClass(ProbeView.class.getName(),
                                ScannedClass.Source.VIEW,
                                List.of("id", "username", "phone", "deptId"),
                                Set.of("username"), Set.of("id"), Set.of("/sys/probe"))),
                Map.of(), 0L, 0L));
        guard = new ColumnCriteriaGuard(columnScopeResolver, scanBaseline);
    }

    private void hidden(String... fields) {
        Mockito.when(columnScopeResolver.resolveRead(ArgumentMatchers.<Set<String>>any()))
                .thenReturn(Mono.just(ColumnScope.of(Map.of(ProbeView.class.getName(), Set.of(fields)))));
    }

    private void nothingHidden() {
        Mockito.when(columnScopeResolver.resolveRead(ArgumentMatchers.<Set<String>>any()))
                .thenReturn(Mono.just(ColumnScope.none()));
    }

    @Test
    void hiddenFieldUsedAsConditionIsRejected() {
        hidden("phone");

        StepVerifier.create(guard.rejectIfHidden(ProbeView.class,
                        ColumnCriteriaGuard.conditions("phone", "138")))
                .expectErrorSatisfies(error -> {
                    assertEquals(1980, ((PermissionColumnCriteriaLockedException) error).getCode());
                    assertEquals("phone", ((PermissionColumnCriteriaLockedException) error).getField());
                })
                .verify();
    }

    @Test
    void numericConditionIsRejected() {
        hidden("deptId");

        StepVerifier.create(guard.rejectIfHidden(ProbeView.class,
                        ColumnCriteriaGuard.conditions("deptId", 1752035019016000L)))
                .expectError(PermissionColumnCriteriaLockedException.class)
                .verify();
    }

    @Test
    void hiddenFieldWithNullValuePasses() {
        hidden("phone");

        StepVerifier.create(guard.rejectIfHidden(ProbeView.class,
                        ColumnCriteriaGuard.conditions("phone", null, "username", "zhang")))
                .verifyComplete();
    }

    @Test
    void blankAndEmptyCollectionValuesPass() {
        hidden("phone");

        StepVerifier.create(guard.rejectIfHidden(ProbeView.class, ColumnCriteriaGuard.conditions(
                        "phone", "   ", "username", List.of(), "deptId", Map.of())))
                .verifyComplete();
    }

    @Test
    void visibleFieldAsConditionPasses() {
        hidden("phone");

        StepVerifier.create(guard.rejectIfHidden(ProbeView.class,
                        ColumnCriteriaGuard.conditions("username", "zhang")))
                .verifyComplete();
    }

    @Test
    void structFieldConditionPasses() {
        hidden("id");

        StepVerifier.create(guard.rejectIfHidden(ProbeView.class,
                        ColumnCriteriaGuard.conditions("id", 7L)))
                .verifyComplete();
    }

    @Test
    void emptyScopePassesEverything() {
        nothingHidden();

        StepVerifier.create(guard.rejectIfHidden(ProbeView.class, ColumnCriteriaGuard.conditions(
                        "phone", "138", "username", "zhang")))
                .verifyComplete();
    }

    @Test
    void noConditionsSkipResolutionEntirely() {
        StepVerifier.create(guard.rejectIfHidden(ProbeView.class, ColumnCriteriaGuard.conditions()))
                .verifyComplete();
        Mockito.verify(columnScopeResolver, Mockito.never()).resolveRead(ArgumentMatchers.<Set<String>>any());
    }

    @Test
    void resolutionUsesTheDeclaredViewClass() {
        hidden("phone");

        StepVerifier.create(guard.rejectIfHidden(ProbeView.class,
                        ColumnCriteriaGuard.conditions("phone", "138")))
                .expectError(PermissionColumnCriteriaLockedException.class)
                .verify();

        Mockito.verify(columnScopeResolver)
                .resolveRead(Set.of(ProbeView.class.getName()));
    }

    @Test
    void unscannedClassStillHonoursScope() {
        Mockito.when(columnScopeResolver.resolveRead(ArgumentMatchers.<Set<String>>any()))
                .thenReturn(Mono.just(ColumnScope.of(Map.of(UnscannedView.class.getName(), Set.of("phone")))));

        StepVerifier.create(guard.rejectIfHidden(UnscannedView.class,
                        ColumnCriteriaGuard.conditions("phone", "138")))
                .expectError(PermissionColumnCriteriaLockedException.class)
                .verify();
    }

    @Test
    void firstSubmittedHiddenFieldWins() {
        hidden("username", "phone");

        StepVerifier.create(guard.rejectIfHidden(ProbeView.class, ColumnCriteriaGuard.conditions(
                        "username", "zhang", "phone", "138")))
                .expectErrorSatisfies(error -> assertEquals("username",
                        ((PermissionColumnCriteriaLockedException) error).getField()))
                .verify();
    }

    @Test
    void oddNumberOfPairsIsTreatedAsNoCondition() {
        hidden("phone");

        StepVerifier.create(guard.rejectIfHidden(ProbeView.class, ColumnCriteriaGuard.conditions("phone")))
                .verifyComplete();
    }
}
