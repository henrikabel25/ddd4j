package com.ddd4j.application.service.permissionColumn;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.ddd4j.application.service.permissionColumn.dto.RuleConsoleView;
import com.ddd4j.domain.permissionColumn.exception.PermissionColumnTargetClassInvalidException;
import com.ddd4j.infrastructure.persistence.entity.PermissionColumnRuleEntity;
import com.ddd4j.infrastructure.persistence.r2dbc.PermissionColumnRuleRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.r2dbc.core.R2dbcEntityTemplate;
import reactor.core.publisher.Flux;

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

/**
 * 配置台读模型用例（序号 5 / C-5）：一次取数返回<b>该数据类</b>的字段面 + 三个动作各一份卡片，
 * 每张卡片按主体组分列、逐组带自己的版本戳（D15 的粒度）。
 * <p>两条不能退让的口径：类不在扫描清单里<b>不报错</b>（否则改名后的历史规则既看不见也删不掉）、
 * 规则里屏蔽了但已扫不到的字段<b>必须出现在候选里</b>（否则那把叉永远去不掉）。
 */
class PermissionColumnRuleConsoleTest {

    private static final String VIEW = "com.ddd4j.application.service.user.dto.SysUserView";

    private PermissionColumnRuleRepository repository;

    private ScanBaseline scanBaseline;

    private PermissionColumnRuleQueryService queryService;

    @BeforeEach
    void wireMocks() {
        repository = mock(PermissionColumnRuleRepository.class);
        scanBaseline = mock(ScanBaseline.class);
        queryService = new PermissionColumnRuleQueryService(mock(R2dbcEntityTemplate.class),
                mock(com.ddd4j.application.service.permissionColumn.dto.PermissionColumnRuleViewMapStruct.class),
                new ObjectMapper(), repository, scanBaseline, new RuleSubjectFingerprint(new ObjectMapper()),
                mock(com.ddd4j.application.service.role.OwnerRoleChecker.class));

        when(scanBaseline.scanned(VIEW)).thenReturn(Optional.of(new ScannedClass(VIEW, ScannedClass.Source.VIEW,
                List.of("id", "username", "phone", "nickname"), Set.of("username"), Set.of("id"),
                Set.of("/sys/user"))));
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
        // 同一主体组两行（version 3+2）→ 同戳 2:5:0；另一主体组一行 → 各算各的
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
        // 组 A 两行（version 3+2、id 1+2）→ 2:5:3:0；组 B 一行（version 5、id 3）→ 1:5:3:0
        assertEquals(List.of("2:5:3:0"), versionA.stream().distinct().toList());
        assertEquals(List.of("1:5:3:0"), versionB.stream().distinct().toList());
    }

    @Test
    void unknownClassShouldStillReturnItsRulesWithoutTheFieldFace() {
        when(scanBaseline.scanned(anyString())).thenReturn(Optional.empty());
        givenRows(row(1L, "READ", "[1]", null, "[\"phone\"]", 3L));

        RuleConsoleView view = queryService.ruleConsole(VIEW).block();

        assertFalse(view.isKnown());
        // 字段面空：类已扫不到，清单/置灰都无从谈起
        assertTrue(view.getStructFields().isEmpty());
        assertTrue(view.getRequiredFields().isEmpty());
        assertTrue(view.getLockedFields().isEmpty());
        assertTrue(view.getPagePaths().isEmpty());
        // 但规则里叉过的字段必须还能看见，否则这把叉永远去不掉（宁多勿少）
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

        // 候选按扫描出来的字段顺序（源码声明顺序），不做字典序重排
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

    // ------------------------------------------------------------------ 造数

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
