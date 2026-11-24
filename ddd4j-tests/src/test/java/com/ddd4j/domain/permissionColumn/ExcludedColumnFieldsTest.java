package com.ddd4j.domain.permissionColumn;

import com.ddd4j.domain.permissionColumn.exception.PermissionColumnExcludedFieldUnknownException;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ExcludedColumnFieldsTest {

    private static final String VIEW = "com.x.SysUserView";

    @Test
    void emptyListMeansNothingExcluded() {
        ExcludedColumnFields fields = new ExcludedColumnFields(VIEW, List.of());
        assertTrue(fields.hidesNothing());
        assertFalse(fields.hides("phone"));
        assertEquals(List.of(), fields.fields());
    }

    @Test
    void nullListMeansNothingExcluded() {
        assertTrue(new ExcludedColumnFields(VIEW, null).hidesNothing());
    }

    @Test
    void blankElementShouldBeRejected() {
        assertThrows(PermissionColumnExcludedFieldUnknownException.class,
                () -> new ExcludedColumnFields(VIEW, List.of("phone", " ")));
        assertThrows(PermissionColumnExcludedFieldUnknownException.class,
                () -> new ExcludedColumnFields(VIEW, List.of("")));
    }

    @Test
    void nullElementShouldBeRejected() {
        List<String> withNull = new java.util.ArrayList<>();
        withNull.add(null);
        assertThrows(PermissionColumnExcludedFieldUnknownException.class,
                () -> new ExcludedColumnFields(VIEW, withNull));
    }

    @Test
    void blankTargetClassShouldBeRejected() {
        assertThrows(PermissionColumnExcludedFieldUnknownException.class,
                () -> new ExcludedColumnFields("  ", List.of("phone")));
    }

    @Test
    void duplicateFieldsShouldBeMergedAndTrimmed() {
        ExcludedColumnFields fields = new ExcludedColumnFields(VIEW, List.of(" phone ", "phone"));
        assertEquals(List.of("phone"), fields.fields());
        assertTrue(fields.hides("phone"));
    }

    @Test
    void matchingIsExactCaseSensitiveName() {
        ExcludedColumnFields fields = new ExcludedColumnFields(VIEW, List.of("phone"));
        assertFalse(fields.hides("PhoneNumber"));
        assertFalse(fields.hides("ph"));
    }

    @Test
    void fieldNotOnTheClassShouldBeRejectedWithoutDatabase() {
        ExcludedColumnFields fields = new ExcludedColumnFields(VIEW, List.of("phone", "notAField"));
        assertThrows(PermissionColumnExcludedFieldUnknownException.class,
                () -> fields.requireBelongTo(Set.of("phone", "name")));
        assertThrows(PermissionColumnExcludedFieldUnknownException.class,
                () -> fields.requireBelongTo(null));
        assertEquals(new ExcludedColumnFields(VIEW, List.of("phone")),
                new ExcludedColumnFields(VIEW, List.of("phone")).requireBelongTo(Set.of("phone", "name")));
    }
}
