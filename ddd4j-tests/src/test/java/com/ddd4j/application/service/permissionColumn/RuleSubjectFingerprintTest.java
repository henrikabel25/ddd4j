package com.ddd4j.application.service.permissionColumn;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.ddd4j.domain.permissionColumn.ColumnRuleAction;
import com.ddd4j.domain.permissionColumn.PermissionColumnRuleBasicInfo;
import com.ddd4j.infrastructure.persistence.entity.PermissionColumnRuleEntity;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 主体组指纹（坐标第三段）用例：库里那五行 JSON 折出来的键，必须和值对象算出来的一字不差——
 * 配置台回传的键与保存时比对的键一旦不是同一份拼法，"保存本组"会永远报版本冲突。
 */
class RuleSubjectFingerprintTest {

    private static final String VIEW = "com.ddd4j.application.service.user.dto.SysUserView";

    private final RuleSubjectFingerprint fingerprint = new RuleSubjectFingerprint(new ObjectMapper());

    @Test
    void storedRowShouldFoldIntoTheSameKeyAsTheValueObject() {
        PermissionColumnRuleEntity row = row("READ", "[2,1]", null, "[7]", null, "[9]");

        String expected = PermissionColumnRuleBasicInfo.subjectKeyOf(List.of(2L, 1L), List.of(), List.of(7L),
                List.of(), List.of(9L));
        assertEquals(expected, fingerprint.of(row));
    }

    @Test
    void dirtySubjectJsonShouldFoldIntoNoSubjectInsteadOfThrowing() {
        PermissionColumnRuleEntity row = row("READ", "不是数组", null, null, null, null);

        String emptyGroup = PermissionColumnRuleBasicInfo.subjectKeyOf(List.of(), List.of(), List.of(), List.of(),
                List.of());
        assertEquals(emptyGroup, fingerprint.of(row));
    }

    @Test
    void groupRowsShouldMatchActionAndSubjectExactly() {
        PermissionColumnRuleEntity readGroupA = row("READ", "[1]", null, null, null, null);
        PermissionColumnRuleEntity readGroupB = row("READ", null, "[1]", null, null, null);
        PermissionColumnRuleEntity createGroupA = row("CREATE", "[1]", null, null, null, null);

        List<PermissionColumnRuleEntity> rows = List.of(readGroupA, readGroupB, createGroupA);
        String groupA = fingerprint.of(readGroupA);

        assertEquals(List.of(readGroupA), fingerprint.groupRows(rows, ColumnRuleAction.READ, groupA));
        assertEquals(List.of(createGroupA), fingerprint.groupRows(rows, ColumnRuleAction.CREATE, groupA));
        assertEquals(List.of(readGroupB), fingerprint.groupRows(rows, ColumnRuleAction.READ,
                fingerprint.of(readGroupB)));
    }

    @Test
    void rowsWithoutCoordinateShouldBeRecognisedAsSuch() {
        assertTrue(fingerprint.hasCoordinate(row("READ", "[1]", null, null, null, null)));

        PermissionColumnRuleEntity legacy = row("READ", "[1]", null, null, null, null);
        legacy.setTargetClass("");
        assertFalse(fingerprint.hasCoordinate(legacy));

        PermissionColumnRuleEntity badAction = row("DROP", "[1]", null, null, null, null);
        assertFalse(fingerprint.hasCoordinate(badAction));
        assertNull(fingerprint.actionOf(badAction));
    }

    private PermissionColumnRuleEntity row(String action, String roleIds, String deptIds, String deptTreeIds,
                                           String postIds, String userIds) {
        PermissionColumnRuleEntity entity = new PermissionColumnRuleEntity();
        entity.setTargetClass(VIEW);
        entity.setAction(action);
        entity.setRoleIds(roleIds);
        entity.setDeptIds(deptIds);
        entity.setDeptTreeIds(deptTreeIds);
        entity.setPostIds(postIds);
        entity.setUserIds(userIds);
        return entity;
    }
}
