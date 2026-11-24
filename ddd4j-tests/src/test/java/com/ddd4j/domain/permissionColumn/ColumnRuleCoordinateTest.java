package com.ddd4j.domain.permissionColumn;

import com.ddd4j.domain.permissionColumn.exception.PermissionColumnActionInvalidException;
import com.ddd4j.domain.permissionColumn.exception.PermissionColumnTargetClassInvalidException;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ColumnRuleCoordinateTest {

    @Test
    void validCoordinateShouldKeepTrimmedClassName() {
        ColumnRuleCoordinate coordinate = new ColumnRuleCoordinate(" com.ddd4j.web.view.SysUserView ",
                ColumnRuleAction.READ);
        assertEquals("com.ddd4j.web.view.SysUserView", coordinate.targetClass());
        assertEquals(ColumnRuleAction.READ, coordinate.action());
    }

    @Test
    void blankClassNameShouldBeRejected() {
        assertThrows(PermissionColumnTargetClassInvalidException.class,
                () -> new ColumnRuleCoordinate("   ", ColumnRuleAction.UPDATE));
        assertThrows(PermissionColumnTargetClassInvalidException.class,
                () -> new ColumnRuleCoordinate(null, ColumnRuleAction.UPDATE));
    }

    @Test
    void classNameThatIsNotAClassNameShouldBeRejected() {
        assertThrows(PermissionColumnTargetClassInvalidException.class,
                () -> ColumnRuleCoordinate.of("java.util.List<com.x.SysUserView>", "READ"));
        assertThrows(PermissionColumnTargetClassInvalidException.class,
                () -> ColumnRuleCoordinate.of("com.x. SysUserView", "READ"));
        assertThrows(PermissionColumnTargetClassInvalidException.class,
                () -> ColumnRuleCoordinate.of("SysUserView[]", "READ"));
    }

    @Test
    void illegalActionShouldBeRejected() {
        assertThrows(PermissionColumnActionInvalidException.class,
                () -> ColumnRuleCoordinate.of("com.x.SysUserView", "DELETE"));
        assertThrows(PermissionColumnActionInvalidException.class,
                () -> ColumnRuleCoordinate.of("com.x.SysUserView", ""));
        assertThrows(PermissionColumnActionInvalidException.class,
                () -> ColumnRuleCoordinate.of("com.x.SysUserView", null));
    }

    @Test
    void classNameMissingFromScannedInventoryShouldBeRejectedWithoutDatabase() {
        ColumnRuleCoordinate coordinate = ColumnRuleCoordinate.of("com.x.SysUserView", "read");
        assertEquals(ColumnRuleAction.READ, coordinate.action());
        assertThrows(PermissionColumnTargetClassInvalidException.class,
                () -> coordinate.requireKnownIn(Set.of("com.x.SysPostView")));
        assertThrows(PermissionColumnTargetClassInvalidException.class,
                () -> coordinate.requireKnownIn(null));
        assertEquals(coordinate, coordinate.requireKnownIn(Set.of("com.x.SysUserView")));
    }
}
