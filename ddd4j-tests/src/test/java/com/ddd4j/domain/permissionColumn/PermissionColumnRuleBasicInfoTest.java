package com.ddd4j.domain.permissionColumn;

import com.ddd4j.domain.DomainException;
import com.ddd4j.domain.permissionColumn.exception.PermissionColumnActionInvalidException;
import com.ddd4j.domain.permissionColumn.exception.PermissionColumnSubjectDuplicateException;
import com.ddd4j.domain.permissionColumn.exception.PermissionColumnSubjectRequiredException;
import com.ddd4j.domain.permissionColumn.exception.PermissionColumnTargetClassInvalidException;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 序号 5 的新坐标值对象用例：坐标三段（数据类 / 动作 / 主体组指纹）+ 黑名单语义 + 五类主体。
 * 全部不需要数据库与扫描清单配合就能拒绝脏数据（F1 验收 4 的口径）。
 */
class PermissionColumnRuleBasicInfoTest {

    private static final String VIEW = "com.ddd4j.application.service.user.dto.SysUserView";

    private static final String OTHER_VIEW = "com.ddd4j.application.service.dept.dto.SysDeptView";

    @Test
    void stringEntryPointShouldNormalizeCoordinateSubjectsAndBlacklist() {
        PermissionColumnRuleBasicInfo info = PermissionColumnRuleBasicInfo.of(VIEW, "read",
                List.of(2L, 1L), null, List.of(7L), List.of(), List.of(9L), List.of(" phone "));

        assertEquals(VIEW, info.targetClass());
        assertEquals(ColumnRuleAction.READ, info.action());
        assertEquals(List.of(1L, 2L), info.roleIds());
        assertEquals(List.of(), info.deptIds());
        assertEquals(List.of(7L), info.deptTreeIds());
        assertEquals(List.of("phone"), info.excludedFieldNames());
        assertTrue(info.excludedFields().hides("phone"));
    }

    @Test
    void subjectKeyShouldIgnoreOrderButNeverMixDimensions() {
        String ascending = subjectKey(List.of(1L, 2L), List.of(), List.of(), List.of(), List.of(9L));
        String descending = subjectKey(List.of(2L, 1L), List.of(), List.of(), List.of(), List.of(9L));
        assertEquals(ascending, descending);

        // 角色 9 / 部门 9 / 部门树 9 是三个不同的主体组：数字相同不等于主体相同
        String role1Dept9 = subjectKey(List.of(1L), List.of(9L), List.of(), List.of(), List.of());
        String role1DeptTree9 = subjectKey(List.of(1L), List.of(), List.of(9L), List.of(), List.of());
        assertFalse(ascending.equals(role1Dept9));
        assertFalse(role1Dept9.equals(role1DeptTree9));
    }

    @Test
    void emptyBlacklistMeansNothingCrossed() {
        PermissionColumnRuleBasicInfo info = PermissionColumnRuleBasicInfo.of(VIEW, "UPDATE",
                List.of(1L), List.of(), List.of(), List.of(), List.of(), List.of());

        // 黑名单语义（D2/D20）：空清单 = 一个都不叉 = 该动作下全部字段可见，不是老白名单的"全部禁止"
        assertTrue(info.excludedFields().hidesNothing());
        assertTrue(info.excludedFieldNames().isEmpty());
    }

    @Test
    void ruleWithoutSubjectShouldBeRejected() {
        DomainException thrown = assertThrows(PermissionColumnSubjectRequiredException.class,
                () -> PermissionColumnRuleBasicInfo.of(VIEW, "READ", List.of(), null, List.of(), List.of(), null,
                        List.of("phone")));
        assertEquals(1961, thrown.getCode());
    }

    @Test
    void duplicateSubjectIdInSameDimensionShouldBeRejected() {
        assertThrows(PermissionColumnSubjectDuplicateException.class,
                () -> PermissionColumnRuleBasicInfo.of(VIEW, "READ", List.of(3L, 3L), List.of(), List.of(), List.of(),
                        List.of(), List.of()));
    }

    @Test
    void actionOutsideThreeValuesShouldBeRejected() {
        DomainException thrown = assertThrows(PermissionColumnActionInvalidException.class,
                () -> PermissionColumnRuleBasicInfo.of(VIEW, "DELETE", List.of(1L), List.of(), List.of(), List.of(),
                        List.of(), List.of()));
        assertEquals(1973, thrown.getCode());
        assertThrows(PermissionColumnActionInvalidException.class,
                () -> PermissionColumnRuleBasicInfo.of(VIEW, null, List.of(1L), List.of(), List.of(), List.of(),
                        List.of(), List.of()));
    }

    @Test
    void malformedClassNameShouldBeRejected() {
        DomainException blank = assertThrows(PermissionColumnTargetClassInvalidException.class,
                () -> PermissionColumnRuleBasicInfo.of("   ", "READ", List.of(1L), List.of(), List.of(), List.of(),
                        List.of(), List.of()));
        assertEquals(1972, blank.getCode());
        assertThrows(PermissionColumnTargetClassInvalidException.class,
                () -> PermissionColumnRuleBasicInfo.of("java.util.List<com.ddd4j.application.SysUserView>", "READ",
                        List.of(1L), List.of(), List.of(), List.of(), List.of(), List.of()));
    }

    @Test
    void blacklistOfAnotherClassShouldBeRejected() {
        DomainException thrown = assertThrows(PermissionColumnTargetClassInvalidException.class,
                () -> new PermissionColumnRuleBasicInfo(new ColumnRuleCoordinate(VIEW, ColumnRuleAction.READ),
                        List.of(1L), List.of(), List.of(), List.of(), List.of(),
                        new ExcludedColumnFields(OTHER_VIEW, List.of("phone"))));
        // 屏蔽清单挂的类必须就是坐标那个类，否则"屏蔽了谁的 phone"无法解释
        assertEquals(1972, thrown.getCode());
    }

    @Test
    void nullCoordinateShouldBeRejected() {
        DomainException thrown = assertThrows(PermissionColumnTargetClassInvalidException.class,
                () -> new PermissionColumnRuleBasicInfo(null, List.of(1L), List.of(), List.of(), List.of(),
                        List.of(), null));
        assertEquals(1972, thrown.getCode());
    }

    private static String subjectKey(List<Long> roleIds, List<Long> deptIds, List<Long> deptTreeIds,
                                     List<Long> postIds, List<Long> userIds) {
        return PermissionColumnRuleBasicInfo.subjectKeyOf(roleIds, deptIds, deptTreeIds, postIds, userIds);
    }
}
