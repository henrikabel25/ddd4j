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

class ColumnScopeWriteGuardTest {

    private ColumnScopeResolver columnScopeResolver;
    private ScanBaseline scanBaseline;
    private ColumnScopeWriteGuard guard;

    public static class ProbeCommand {
        public Long id;
        public String username;
        public String phone;
        public Integer sortOrder;
        public int level;
        public String remark;
        public String extra;
    }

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

    @Test
    void hiddenFieldNotSubmittedBackfillsOldValue() {
        hidden(ColumnRuleAction.UPDATE, "phone");
        ProbeCommand command = command("zhangsan", null, 5, 3);

        StepVerifier.create(guard.guardUpdate(ProbeCommand.class, command, new ProbeDomain()))
                .verifyComplete();

        assertEquals("13800000000", command.phone);
    }

    @Test
    void hiddenFieldWithSameValuePasses() {
        hidden(ColumnRuleAction.UPDATE, "phone");
        ProbeCommand command = command("zhangsan", "13800000000", 5, 3);

        StepVerifier.create(guard.guardUpdate(ProbeCommand.class, command, new ProbeDomain()))
                .verifyComplete();

        assertEquals("13800000000", command.phone);
    }

    @Test
    void hiddenFieldWithChangedValueIsRejected() {
        hidden(ColumnRuleAction.UPDATE, "phone");
        ProbeCommand command = command("zhangsan", "13900000000", 5, 3);

        StepVerifier.create(guard.guardUpdate(ProbeCommand.class, command, new ProbeDomain()))
                .expectErrorSatisfies(error -> {
                    PermissionColumnFieldLockedException e = (PermissionColumnFieldLockedException) error;
                    assertEquals(1979, e.getCode());
                    assertEquals("error.permissionColumn.fieldLocked", e.getMessageKey());
                    assertEquals("phone", e.getField());
                    assertTrue(List.of(e.getArgs()).contains("phone"));
                })
                .verify();

        assertEquals("13900000000", command.phone);
    }

    @Test
    void hiddenPrimitiveFieldNotSubmittedBackfillsInsteadOfZero() {
        hidden(ColumnRuleAction.UPDATE, "level");
        ProbeCommand command = command("zhangsan", "13800000000", 5, 0);

        StepVerifier.create(guard.guardUpdate(ProbeCommand.class, command, new ProbeDomain()))
                .verifyComplete();

        assertEquals(3, command.level);
    }

    @Test
    void hiddenPrimitiveFieldWithChangedValueIsRejected() {
        hidden(ColumnRuleAction.UPDATE, "level");
        ProbeCommand command = command("zhangsan", "13800000000", 5, 9);

        StepVerifier.create(guard.guardUpdate(ProbeCommand.class, command, new ProbeDomain()))
                .expectError(PermissionColumnFieldLockedException.class)
                .verify();
    }

    @Test
    void firstChangedHiddenFieldWins() {
        hidden(ColumnRuleAction.UPDATE, "phone", "sortOrder");
        ProbeCommand command = command("zhangsan", "13800000000", 8, 3);

        StepVerifier.create(guard.guardUpdate(ProbeCommand.class, command, new ProbeDomain()))
                .expectErrorSatisfies(error -> assertEquals("sortOrder",
                        ((PermissionColumnFieldLockedException) error).getField()))
                .verify();
    }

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

    @Test
    void createNeverRejectsWholeCommand() {
        hidden(ColumnRuleAction.CREATE, "username", "phone", "sortOrder", "level");
        ProbeCommand command = command("zhangsan", "13900000000", 5, 9);

        StepVerifier.create(guard.guardCreate(ProbeCommand.class, command))
                .verifyComplete();
    }

    @Test
    void missingLocatorKeyIsRejected() {
        ProbeCommand command = command("zhangsan", null, null, 0);
        command.id = null;

        StepVerifier.create(guard.requireUpdateKey(ProbeCommand.class, command))
                .expectErrorSatisfies(error -> assertEquals(1978,
                        ((PermissionColumnKeyMissingException) error).getCode()))
                .verify();
    }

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

    @Test
    void unsubmittedHiddenFieldDoesNotTriggerUnconfirmed() {
        hidden(ColumnRuleAction.UPDATE, "phone");
        ProbeCommand command = command("zhangsan", null, null, 0);

        StepVerifier.create(guard.guardUpdate(ProbeCommand.class, command, new ProbeDomain()))
                .verifyComplete();
    }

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

    @Test
    void missingOldDomainFailsOpen() {
        ProbeCommand command = command("zhangsan", "13900000000", 8, 9);

        StepVerifier.create(guard.guardUpdate(ProbeCommand.class, command, null))
                .verifyComplete();

        assertEquals("13900000000", command.phone);
        Mockito.verifyNoInteractions(columnScopeResolver);
    }

    @Test
    void hiddenFieldWithoutOldCounterpartIsRejected() {
        hidden(ColumnRuleAction.UPDATE, "remark");
        ProbeCommand command = command("zhangsan", "13800000000", 5, 3);
        command.remark = "新写进来的备注";

        StepVerifier.create(guard.guardUpdate(ProbeCommand.class, command, new ProbeDomain()))
                .expectError(PermissionColumnFieldLockedException.class)
                .verify();
    }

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
