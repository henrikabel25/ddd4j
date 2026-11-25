package com.ddd4j.application.service.permissionColumn;

import com.ddd4j.domain.menu.exception.MenuPermissionDeniedException;
import com.ddd4j.domain.permissionColumn.ColumnRuleAction;
import com.ddd4j.domain.permissionColumn.exception.PermissionColumnFieldLockedException;
import com.ddd4j.domain.permissionColumn.exception.PermissionColumnKeyMissingException;
import com.ddd4j.domain.permissionColumn.exception.PermissionColumnNewFieldUnconfirmedException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;
import org.mockito.Mockito;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * F5 写侧生效点②（序号 7）：坐标换成 {@code (command 类, 动作)} 后的 D14′ 三态、1978、1975、V9 整条拒绝。
 * <p>解析器打桩只给<b>屏蔽集</b>（黑名单语义），清单用真 {@link ScanBaseline}（{@code publish} 是同包入口），
 * 因为 1975 与结构字段豁免的判据全在清单里——打桩会把"清单来源换成 F2 扫描"这条改动测没了。
 */
class ColumnScopeWriteGuardTest {

    private ColumnScopeResolver columnScopeResolver;
    private ScanBaseline scanBaseline;
    private ColumnScopeWriteGuard guard;

    /** 主夹具：id 结构、username 必填、phone/sortOrder/level 是可被叉的业务字段、extra 故意不在清单里。 */
    public static class ProbeCommand {
        public Long id;
        public String username;
        public String phone;
        public Integer sortOrder;
        public int level;
        public String remark;
        public String extra;
    }

    /** 领域侧有 record 值对象（命令收裸串）的夹具：recordValueObject 那条用例用。 */
    public record Username(String value) {
    }

    public static class AccountHolder {
        public Username username = new Username("zhangsan");
    }

    public static class RecordCommand {
        public Long id;
        public String username;
    }

    public static class RecordDomain {
        public Long id = 7L;
        public AccountHolder account = new AccountHolder();
    }

    public static class ProbeDomain {
        public Long id = 7L;
        public String username = "zhangsan";
        public String phone = "13800000000";
        public Integer sortOrder = 5;
        public int level = 3;
    }

    /** 只有一个业务字段的夹具：用来验 V9"整条命令不可改"。 */
    public static class NarrowCommand {
        public Long id;
        public String name;
    }

    @BeforeEach
    void setUp() {
        columnScopeResolver = Mockito.mock(ColumnScopeResolver.class);
        scanBaseline = new ScanBaseline();
        scanBaseline.publish(new ScanBaseline.ScanResult(java.util.Map.of(
                ProbeCommand.class.getName(), new ScannedClass(ProbeCommand.class.getName(),
                        ScannedClass.Source.COMMAND,
                        List.of("id", "username", "phone", "sortOrder", "level", "remark"),
                        Set.of("username"), Set.of("id"), Set.of("/sys/probe")),
                NarrowCommand.class.getName(), new ScannedClass(NarrowCommand.class.getName(),
                        ScannedClass.Source.COMMAND,
                        List.of("id", "name"), Set.of("name"), Set.of("id"), Set.of("/sys/narrow"))),
                java.util.Map.of(), 0L, 0L));
        guard = new ColumnScopeWriteGuard(columnScopeResolver, scanBaseline);
    }

    private void hidden(ColumnRuleAction action, String... fields) {
        Mockito.when(columnScopeResolver.resolveWrite(ArgumentMatchers.<Class<?>>any(),
                        ArgumentMatchers.eq(action)))
                .thenReturn(Mono.just(Set.of(fields)));
    }

    private ProbeCommand command(String username, String phone, Integer sortOrder, int level) {
        ProbeCommand command = new ProbeCommand();
        command.id = 7L;
        command.username = username;
        command.phone = phone;
        command.sortOrder = sortOrder;
        command.level = level;
        return command;
    }

    /** D14′ 分支① + A2：屏蔽字段没带值 → 回填旧值后放行，不报错、也不清空已有数据。 */
    @Test
    void hiddenFieldNotSubmittedBackfillsOldValue() {
        hidden(ColumnRuleAction.UPDATE, "phone");
        ProbeCommand command = command("zhangsan", null, 5, 3);

        StepVerifier.create(guard.guardUpdate(ProbeCommand.class, command, new ProbeDomain()))
                .verifyComplete();

        assertEquals("13800000000", command.phone);
    }

    /** D14′ 分支②：屏蔽字段回显旧值提交 → 放行（前端把不可见字段原值带回来不构成越权写入）。 */
    @Test
    void hiddenFieldWithSameValuePasses() {
        hidden(ColumnRuleAction.UPDATE, "phone");
        ProbeCommand command = command("zhangsan", "13800000000", 5, 3);

        StepVerifier.create(guard.guardUpdate(ProbeCommand.class, command, new ProbeDomain()))
                .verifyComplete();

        assertEquals("13800000000", command.phone);
    }

    /** D14′ 分支③：屏蔽字段提交了不同的值 → 1207 拒绝，且报的是带字段名的专用文案键（不是黑话）。 */
    @Test
    void hiddenFieldWithChangedValueIsRejected() {
        hidden(ColumnRuleAction.UPDATE, "phone");
        ProbeCommand command = command("zhangsan", "13900000000", 5, 3);

        StepVerifier.create(guard.guardUpdate(ProbeCommand.class, command, new ProbeDomain()))
                .expectErrorSatisfies(error -> {
                    PermissionColumnFieldLockedException e = (PermissionColumnFieldLockedException) error;
                    assertEquals(1207, e.getCode());
                    assertEquals("error.permissionColumn.fieldLocked", e.getMessageKey());
                    assertEquals("phone", e.getField());
                    assertTrue(List.of(e.getArgs()).contains("phone"));
                })
                .verify();

        assertEquals("13900000000", command.phone);
    }

    /** D19 + 分支①：基本类型字段没带值时停在 java 零值，必须回填旧值，不能被零值写进库。 */
    @Test
    void hiddenPrimitiveFieldNotSubmittedBackfillsInsteadOfZero() {
        hidden(ColumnRuleAction.UPDATE, "level");
        ProbeCommand command = command("zhangsan", "13800000000", 5, 0);

        StepVerifier.create(guard.guardUpdate(ProbeCommand.class, command, new ProbeDomain()))
                .verifyComplete();

        assertEquals(3, command.level);
    }

    /** D19 + 分支③：基本类型字段提交了不同的非零值同样拒绝（旧实现"读被剔、写不拦"的口子已堵）。 */
    @Test
    void hiddenPrimitiveFieldWithChangedValueIsRejected() {
        hidden(ColumnRuleAction.UPDATE, "level");
        ProbeCommand command = command("zhangsan", "13800000000", 5, 9);

        StepVerifier.create(guard.guardUpdate(ProbeCommand.class, command, new ProbeDomain()))
                .expectError(PermissionColumnFieldLockedException.class)
                .verify();
    }

    /** 多个屏蔽字段里只要有一个异值就整条拒，且报的是那个字段。 */
    @Test
    void firstChangedHiddenFieldWins() {
        hidden(ColumnRuleAction.UPDATE, "phone", "sortOrder");
        ProbeCommand command = command("zhangsan", "13800000000", 8, 3);

        StepVerifier.create(guard.guardUpdate(ProbeCommand.class, command, new ProbeDomain()))
                .expectErrorSatisfies(error -> assertEquals("sortOrder",
                        ((PermissionColumnFieldLockedException) error).getField()))
                .verify();
    }

    /** create（V9）：屏蔽字段忽略提交值——对象字段置 null、基本类型落类型零值，其余字段不动。 */
    @Test
    void createIgnoresSubmittedValueOfHiddenFields() {
        hidden(ColumnRuleAction.CREATE, "phone", "level");
        ProbeCommand command = command("zhangsan", "13900000000", 5, 9);

        StepVerifier.create(guard.guardCreate(ProbeCommand.class, command))
                .verifyComplete();

        assertNull(command.phone);
        assertEquals(0, command.level);
        assertEquals("zhangsan", command.username);
        assertEquals(5, command.sortOrder);
    }

    /** create 不判"整条不可改"：字段全被叉也只是忽略提交值，必填缺失由领域校验自然失败（D19）。 */
    @Test
    void createNeverRejectsWholeCommand() {
        hidden(ColumnRuleAction.CREATE, "username", "phone", "sortOrder", "level");
        ProbeCommand command = command("zhangsan", "13900000000", 5, 9);

        StepVerifier.create(guard.guardCreate(ProbeCommand.class, command))
                .verifyComplete();
    }

    /** A6 / 1978：命令有 id 字段却没带定位键 → 报错，堵掉 findById(null) 的假成功。 */
    @Test
    void missingLocatorKeyIsRejected() {
        ProbeCommand command = command("zhangsan", null, null, 0);
        command.id = null;

        StepVerifier.create(guard.requireUpdateKey(ProbeCommand.class, command))
                .expectErrorSatisfies(error -> assertEquals(1978,
                        ((PermissionColumnKeyMissingException) error).getCode()))
                .verify();
    }

    /** 空白字符串 id 也算没带（Long 走 null、字符串走 blank）。 */
    @Test
    void blankLocatorKeyIsRejected() {
        StepVerifier.create(guard.requireUpdateKey(StringKeyCommand.class, new StringKeyCommand()))
                .expectError(PermissionColumnKeyMissingException.class)
                .verify();
    }

    @Test
    void locatorKeyPresentPasses() {
        StepVerifier.create(guard.requireUpdateKey(ProbeCommand.class, command("zhangsan", null, null, 0)))
                .verifyComplete();
    }

    public static class StringKeyCommand {
        public String id = "  ";
        public String name = "n";
    }

    /** A15 / 1975：不在清单里的新增字段，谁提交都拒（提权面），update 与 create 两条路都要拦。 */
    @Test
    void unconfirmedNewFieldIsRejected() {
        hidden(ColumnRuleAction.UPDATE);
        ProbeCommand command = command("zhangsan", null, null, 0);
        command.extra = "刚加的字段";

        StepVerifier.create(guard.guardUpdate(ProbeCommand.class, command, new ProbeDomain()))
                .expectErrorSatisfies(error -> assertEquals(1975,
                        ((PermissionColumnNewFieldUnconfirmedException) error).getCode()))
                .verify();

        StepVerifier.create(guard.guardCreate(ProbeCommand.class, command))
                .expectError(PermissionColumnNewFieldUnconfirmedException.class)
                .verify();
    }

    /** 1975 只看"真带了值"的字段：屏蔽字段没填走 D14′ 分支①，不该被 1975 抢着报。 */
    @Test
    void unsubmittedHiddenFieldDoesNotTriggerUnconfirmed() {
        hidden(ColumnRuleAction.UPDATE, "phone");
        ProbeCommand command = command("zhangsan", null, null, 0);

        StepVerifier.create(guard.guardUpdate(ProbeCommand.class, command, new ProbeDomain()))
                .verifyComplete();
    }

    /** V9：命令里业务字段全被叉 → 整条拒绝，不许"回填旧值后保存成功"白刷 updateTime。 */
    @Test
    void updateWithNoWritableBusinessFieldIsRejected() {
        hidden(ColumnRuleAction.UPDATE, "name");
        NarrowCommand command = new NarrowCommand();
        command.id = 7L;
        command.name = "old";

        StepVerifier.create(guard.guardUpdate(NarrowCommand.class, command, new ProbeDomain()))
                .expectError(MenuPermissionDeniedException.class)
                .verify();
    }

    /** D6：只叉结构字段（id）不构成"整条不可改"，也不参与三态拒绝。 */
    @Test
    void hidingStructFieldDoesNotRejectCommand() {
        hidden(ColumnRuleAction.UPDATE, "id");
        NarrowCommand command = new NarrowCommand();
        command.id = 9L;
        command.name = "n";

        StepVerifier.create(guard.guardUpdate(NarrowCommand.class, command, new ProbeDomain()))
                .verifyComplete();

        assertEquals(9L, command.id);
    }

    /** D9：没配规则 / ADMIN / 解析异常 → 屏蔽集为空 → 命令一个字都不动。 */
    @Test
    void emptyHiddenSetLeavesCommandUntouched() {
        hidden(ColumnRuleAction.UPDATE);
        ProbeCommand command = command("zhangsan", "13900000000", 8, 9);

        StepVerifier.create(guard.guardUpdate(ProbeCommand.class, command, new ProbeDomain()))
                .verifyComplete();

        assertEquals("13900000000", command.phone);
        assertEquals(8, command.sortOrder);
        assertEquals(9, command.level);
    }

    /** 旧领域对象缺失时无从比对 → fail-open 不动命令（与"读不到就放行"的既有口径一致）。 */
    @Test
    void missingOldDomainFailsOpen() {
        ProbeCommand command = command("zhangsan", "13900000000", 8, 9);

        StepVerifier.create(guard.guardUpdate(ProbeCommand.class, command, null))
                .verifyComplete();

        assertEquals("13900000000", command.phone);
        Mockito.verifyNoInteractions(columnScopeResolver);
    }

    /** 屏蔽字段在旧领域对象上找不到同名字段：无法证明"提交值=旧值"，按 fail-closed 拒绝，
     * 不能像旧实现那样保留提交值继续保存（那是越权写入）。 */
    @Test
    void hiddenFieldWithoutOldCounterpartIsRejected() {
        hidden(ColumnRuleAction.UPDATE, "remark");
        ProbeCommand command = command("zhangsan", "13800000000", 5, 3);
        command.remark = "新写进来的备注";

        StepVerifier.create(guard.guardUpdate(ProbeCommand.class, command, new ProbeDomain()))
                .expectError(PermissionColumnFieldLockedException.class)
                .verify();
    }

    /** record 值对象（领域存 Username、命令收裸串）要按内层值比对，否则同值回显会被误判成改值。 */
    @Test
    void recordValueObjectOnDomainSideComparesByInnerValue() {
        hidden(ColumnRuleAction.UPDATE, "username");
        RecordCommand same = new RecordCommand();
        same.id = 7L;
        same.username = "zhangsan";
        StepVerifier.create(guard.guardUpdate(RecordCommand.class, same, new RecordDomain()))
                .verifyComplete();

        RecordCommand changed = new RecordCommand();
        changed.id = 7L;
        changed.username = "lisi";
        StepVerifier.create(guard.guardUpdate(RecordCommand.class, changed, new RecordDomain()))
                .expectError(PermissionColumnFieldLockedException.class)
                .verify();
    }
}
