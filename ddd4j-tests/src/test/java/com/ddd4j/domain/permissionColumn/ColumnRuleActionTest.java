package com.ddd4j.domain.permissionColumn;

import com.ddd4j.domain.permissionColumn.exception.PermissionColumnActionInvalidException;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ColumnRuleActionTest {

    @Test
    void threeActionsParseCaseInsensitiveAndTrimmed() {
        assertEquals(ColumnRuleAction.READ, ColumnRuleAction.from(" read "));
        assertEquals(ColumnRuleAction.CREATE, ColumnRuleAction.from("CREATE"));
        assertEquals(ColumnRuleAction.UPDATE, ColumnRuleAction.from("update"));
    }

    @Test
    void anyOtherActionShouldBeRejected() {
        assertThrows(PermissionColumnActionInvalidException.class, () -> ColumnRuleAction.from("DELETE"));
        assertThrows(PermissionColumnActionInvalidException.class, () -> ColumnRuleAction.from(""));
        assertThrows(PermissionColumnActionInvalidException.class, () -> ColumnRuleAction.from(null));
        assertThrows(PermissionColumnActionInvalidException.class, () -> ColumnRuleAction.from("READ,UPDATE"));
    }
}
