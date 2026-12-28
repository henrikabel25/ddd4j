package com.ddd4j.application.service.permissionColumn;

import tools.jackson.databind.json.JsonMapper;
import com.ddd4j.application.service.role.OwnerRoleChecker;
import com.ddd4j.application.service.permissionColumn.dto.RuleConsoleView;
import com.ddd4j.domain.permissionColumn.exception.PermissionColumnTargetClassInvalidException;
import com.ddd4j.infrastructure.persistence.entity.PermissionColumnRuleEntity;
import com.ddd4j.infrastructure.persistence.r2dbc.PermissionColumnRuleRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.r2dbc.core.R2dbcEntityTemplate;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class PermissionColumnRuleConsoleTest {

    private static final String VIEW = "com.ddd4j.application.service.user.dto.SysUserView";

    private PermissionColumnRuleRepository repository;

    private ScanBaseline scanBaseline;

    private OwnerRoleChecker ownerRoleChecker;

    private ColumnConsoleScopeGuard consoleScopeGuard;

    private PermissionColumnRuleQueryService queryService;

    @BeforeEach
    void wireMocks() {
        repository = mock(PermissionColumnRuleRepository.class);
        scanBaseline = mock(ScanBaseline.class);
        ownerRoleChecker = mock(OwnerRoleChecker.class);
        consoleScopeGuard = mock(ColumnConsoleScopeGuard.class);
        when(ownerRoleChecker.hasOwnerRole(any())).thenReturn(Mono.just(true));
        when(consoleScopeGuard.requireClassAccess(anyString())).thenReturn(Mono.empty());
        when(consoleScopeGuard.visibleFields(anyString()))
                .thenReturn(Mono.just(Set.of("id", "username", "phone", "nickname", "legacyColumn")));
        queryService = new PermissionColumnRuleQueryService(mock(R2dbcEntityTemplate.class),
                mock(com.ddd4j.application.service.permissionColumn.dto.PermissionColumnRuleViewMapStruct.class),
                JsonMapper.builder().build(), repository, scanBaseline, new RuleSubjectFingerprint(JsonMapper.builder().build()),
                ownerRoleChecker, consoleScopeGuard);

        when(scanBaseline.scanned(VIEW)).thenReturn(Optional.of(new ScannedClass(VIEW, ScannedClass.Source.VIEW,
                List.of("id", "username", "phone", "nickname"), Set.of("username"), Set.of("id"),
                Set.of("/sys/user"))));
    }

    @Test
    void nonOwnerShouldOnlySeeOwnVisibleFieldsWithHiddenCount() {
        when(ownerRoleChecker.hasOwnerRole(any())).thenReturn(Mono.just(false));
        when(consoleScopeGuard.requireClassAccess(anyString())).thenReturn(Mono.empty());
        when(consoleScopeGuard.visibleFields(VIEW)).thenReturn(Mono.just(Set.of("id", "username")));
        givenRows(row(1L, "READ", "[1]", null, "[\"phone\",\"legacyColumn\"]", 3L));

        RuleConsoleView view = queryService.ruleConsole(VIEW).block();

        assertFalse(view.isOwner());
        assertEquals(List.of("id", "username"),
                view.getCandidates().stream().map(RuleConsoleView.FieldCandidateView::getKey).toList());
        assertEquals(List.of("id"), view.getStructFields());
        assertEquals(List.of("username"), view.getRequiredFields());
        assertEquals(List.of("id", "username"), view.getLockedFields());
        assertEquals(2, view.getHiddenFieldCount());
        List<RuleConsoleView.RuleItem> readRules = card(view, "READ").getRules();
        assertEquals(1, readRules.size());
        assertTrue(readRules.get(0).getExcludedFields().isEmpty(),
                "看不到的屏蔽字段不能出现在规则回显里");
    }

    @Test
    void shouldAlwaysReturnThreeActionCardsInFixedOrder() {
        givenRows(row(1L, "READ", "[1]", null, "[\"phone\"]", 3L));
        RuleConsoleView view = queryService.ruleConsole(VIEW).block();

        assertEquals(List.of("READ", "CREATE", "UPDATE"),
                view.getActions().stream().map(RuleConsoleView.ActionConsole::getAction).toList());
        assertEquals(0, card(view, "CREATE").getRules().size());
        assertEquals(1, card(view, "READ").getRules().size());
    }

    @Test
    void eachSubjectGroupShouldCarryItsOwnVersionStamp() {
        givenRows(row(1L, "READ", "[1]", null, "[\"phone\"]", 3L),
                row(2L, "READ", "[1]", null, "[\"nickname\"]", 2L),
                row(3L, "READ", null, "[7]", "[]", 5L));
        RuleConsoleView view = queryService.ruleConsole(VIEW).block();

        List<RuleConsoleView.RuleItem> readRules = card(view, "READ").getRules();
        assertEquals(3, readRules.size());
        List<String> keys = readRules.stream().map(RuleConsoleView.RuleItem::getSubjectKey).distinct().toList();
        assertEquals(2, keys.size());

        String groupA = keys.get(0);
        String groupB = keys.get(1);
        List<String> versionA = versions(readRules, groupA);
        List<String> versionB = versions(readRules, groupB);
        assertEquals(List.of("2:5:3:0"), versionA.stream().distinct().toList());
        assertEquals(List.of("1:5:3:0"), versionB.stream().distinct().toList());
    }

    @Test
    void unknownClassShouldStillReturnItsRulesWithoutTheFieldFace() {
        when(scanBaseline.scanned(anyString())).thenReturn(Optional.empty());
        givenRows(row(1L, "READ", "[1]", null, "[\"phone\"]", 3L));

        RuleConsoleView view = queryService.ruleConsole(VIEW).block();

        assertFalse(view.isKnown());
        assertTrue(view.getStructFields().isEmpty());
        assertTrue(view.getRequiredFields().isEmpty());
        assertTrue(view.getLockedFields().isEmpty());
        assertTrue(view.getPagePaths().isEmpty());
        assertEquals(List.of("phone"),
                view.getCandidates().stream().map(RuleConsoleView.FieldCandidateView::getKey).toList());
        assertEquals(1, card(view, "READ").getRules().size());
    }

    @Test
    void excludedFieldsThatVanishedFromTheClassShouldStayEditable() {
        givenRows(row(1L, "READ", "[1]", null, "[\"phone\",\"legacyColumn\"]", 3L));
        RuleConsoleView view = queryService.ruleConsole(VIEW).block();

        List<String> candidates = view.getCandidates().stream().map(RuleConsoleView.FieldCandidateView::getKey).toList();
        assertTrue(candidates.contains("legacyColumn"), "已扫不到的屏蔽字段必须还能在候选里看到");
        assertTrue(candidates.contains("phone"));
    }

    @Test
    void fieldFaceShouldLockStructAndRequiredFields() {
        givenRows();
        RuleConsoleView view = queryService.ruleConsole(VIEW).block();

        assertEquals(List.of("id", "username", "phone", "nickname"),
                view.getCandidates().stream().map(RuleConsoleView.FieldCandidateView::getKey).toList());
        assertEquals(List.of("username"), view.getRequiredFields());
        assertEquals(List.of("id"), view.getStructFields());
        assertEquals(List.of("id", "username"), view.getLockedFields());
    }

    @Test
    void malformedClassNameShouldBeRejected() {
        assertEquals(1972, assertThrows(PermissionColumnTargetClassInvalidException.class,
                () -> queryService.ruleConsole("java.util.List<com.ddd4j.SysUserView>").block()).getCode());
    }

    private void givenRows(PermissionColumnRuleEntity... rows) {
        when(repository.findByTargetClassAndDeleteStatus(anyString(), any())).thenReturn(Flux.just(rows));
    }

    private RuleConsoleView.ActionConsole card(RuleConsoleView view, String action) {
        return view.getActions().stream().filter(c -> action.equals(c.getAction())).findFirst().orElseThrow();
    }

    private List<String> versions(List<RuleConsoleView.RuleItem> items, String subjectKey) {
        return items.stream().filter(item -> subjectKey.equals(item.getSubjectKey()))
                .map(RuleConsoleView.RuleItem::getVersion).toList();
    }

    private PermissionColumnRuleEntity row(Long id, String action, String roleIds, String deptIds, String excluded,
                                           long version) {
        PermissionColumnRuleEntity entity = new PermissionColumnRuleEntity();
        entity.setId(id);
        entity.setTargetClass(VIEW);
        entity.setAction(action);
        entity.setRoleIds(roleIds);
        entity.setDeptIds(deptIds);
        entity.setExcludedFields(excluded);
        entity.setVersion((int) version);
        return entity;
    }
}
