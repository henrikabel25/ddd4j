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

/**
 * F4 条件侧守卫（序号 8）：被屏蔽字段当<b>查询条件</b>要报错（v1 #7 / 验收 A3），
 * 但"字段出现在 query DTO 里却没填值"不算当条件用——否则受限账号连正常搜索都发不出去。
 * <p>解析器打桩给的是 {@link ColumnScope}（与序列化层同一份判定），清单用真 {@link ScanBaseline}，
 * 因为结构字段豁免（D6）的判据在清单里。
 */
class ColumnCriteriaGuardTest {

    private ColumnScopeResolver columnScopeResolver;
    private ScanBaseline scanBaseline;
    private ColumnCriteriaGuard guard;

    /** 夹具视图：id 是结构字段，username/phone/deptId 是可被叉的业务字段。 */
    public static class ProbeView {
        public Long id;
        public String username;
        public String phone;
        public Long deptId;
    }

    /** 清单里没有这个类：验"扫不到 → 结构字段豁免退化成空集，但仍按屏蔽集拦"。 */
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

    /** A3：被屏蔽字段真当了条件 → 明确报错（不许返回空列表），错误码复用 1207、文案点名字段。 */
    @Test
    void hiddenFieldUsedAsConditionIsRejected() {
        hidden("phone");

        StepVerifier.create(guard.rejectIfHidden(ProbeView.class,
                        ColumnCriteriaGuard.conditions("phone", "138")))
                .expectErrorSatisfies(error -> {
                    assertEquals(1207, ((PermissionColumnCriteriaLockedException) error).getCode());
                    assertEquals("phone", ((PermissionColumnCriteriaLockedException) error).getField());
                })
                .verify();
    }

    /** 数值型条件（Long 的 dictId/userId 一类）同样拦得住，不只字符串。 */
    @Test
    void numericConditionIsRejected() {
        hidden("deptId");

        StepVerifier.create(guard.rejectIfHidden(ProbeView.class,
                        ColumnCriteriaGuard.conditions("deptId", 1752035019016000L)))
                .expectError(PermissionColumnCriteriaLockedException.class)
                .verify();
    }

    /** 屏蔽字段只是 DTO 上的一个空属性（没填）→ 放过，这是受限账号能正常搜索的前提。 */
    @Test
    void hiddenFieldWithNullValuePasses() {
        hidden("phone");

        StepVerifier.create(guard.rejectIfHidden(ProbeView.class,
                        ColumnCriteriaGuard.conditions("phone", null, "username", "zhang")))
                .verifyComplete();
    }

    /** 空白串与空集合同样按"没提交"处理（搜索框清空后前端仍会把 key 带上来）。 */
    @Test
    void blankAndEmptyCollectionValuesPass() {
        hidden("phone");

        StepVerifier.create(guard.rejectIfHidden(ProbeView.class, ColumnCriteriaGuard.conditions(
                        "phone", "   ", "username", List.of(), "deptId", Map.of())))
                .verifyComplete();
    }

    /** 没被叉的字段当条件 → 正常放行（黑名单语义：没叉到的就是正常可查）。 */
    @Test
    void visibleFieldAsConditionPasses() {
        hidden("phone");

        StepVerifier.create(guard.rejectIfHidden(ProbeView.class,
                        ColumnCriteriaGuard.conditions("username", "zhang")))
                .verifyComplete();
    }

    /** D6：结构字段（id / deleteStatus 一类）即便被误勾进屏蔽集也不拦条件——列表接口恒按 deleteStatus 过滤。 */
    @Test
    void structFieldConditionPasses() {
        hidden("id");

        StepVerifier.create(guard.rejectIfHidden(ProbeView.class,
                        ColumnCriteriaGuard.conditions("id", 7L)))
                .verifyComplete();
    }

    /** C-3 fail-open：没有任何屏蔽（未登录 / ADMIN / 解析失败被解析器吞掉）→ 不动条件。 */
    @Test
    void emptyScopePassesEverything() {
        nothingHidden();

        StepVerifier.create(guard.rejectIfHidden(ProbeView.class, ColumnCriteriaGuard.conditions(
                        "phone", "138", "username", "zhang")))
                .verifyComplete();
    }

    /** 空条件（用户没填任何搜索项，最常见的整页加载）连解析都不该发起，更不能报错。 */
    @Test
    void noConditionsSkipResolutionEntirely() {
        StepVerifier.create(guard.rejectIfHidden(ProbeView.class, ColumnCriteriaGuard.conditions()))
                .verifyComplete();
        Mockito.verify(columnScopeResolver, Mockito.never()).resolveRead(ArgumentMatchers.<Set<String>>any());
    }

    /** 坐标是 (数据类, READ)：调用点报哪个类就按哪个类判，别家的屏蔽集串不过来。 */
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

    /** 清单扫不到的类：屏蔽集说什么就拦什么（宁拦不放过），只是没有结构字段豁免可用。 */
    @Test
    void unscannedClassStillHonoursScope() {
        Mockito.when(columnScopeResolver.resolveRead(ArgumentMatchers.<Set<String>>any()))
                .thenReturn(Mono.just(ColumnScope.of(Map.of(UnscannedView.class.getName(), Set.of("phone")))));

        StepVerifier.create(guard.rejectIfHidden(UnscannedView.class,
                        ColumnCriteriaGuard.conditions("phone", "138")))
                .expectError(PermissionColumnCriteriaLockedException.class)
                .verify();
    }

    /** 两个屏蔽字段都当了条件：报第一个（LinkedHashMap 保序，前端只看得到一个字段名就够了）。 */
    @Test
    void firstSubmittedHiddenFieldWins() {
        hidden("username", "phone");

        StepVerifier.create(guard.rejectIfHidden(ProbeView.class, ColumnCriteriaGuard.conditions(
                        "username", "zhang", "phone", "138")))
                .expectErrorSatisfies(error -> assertEquals("username",
                        ((PermissionColumnCriteriaLockedException) error).getField()))
                .verify();
    }

    /** 调用点写漏一半参数是编码错误：按空条件放行 + warn，不许把业务列表打成 500。 */
    @Test
    void oddNumberOfPairsIsTreatedAsNoCondition() {
        hidden("phone");

        StepVerifier.create(guard.rejectIfHidden(ProbeView.class, ColumnCriteriaGuard.conditions("phone")))
                .verifyComplete();
    }
}
