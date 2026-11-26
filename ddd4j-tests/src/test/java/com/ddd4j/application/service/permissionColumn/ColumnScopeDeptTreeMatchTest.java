package com.ddd4j.application.service.permissionColumn;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.ddd4j.infrastructure.persistence.entity.PermissionColumnRuleEntity;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 「部门以及以下」在列侧的命中口径（D25）：规则里存的是<b>父部门</b>，判定看用户直属部门的祖先链（含自身），
 * 所以配父部门能盖到子部门的人，反向（配子部门管父部门的人）盖不到。
 * <p>另外三列口径不变（D13）：{@code dept_ids} 仍是精确相等不递归、岗位不展开、角色/人员取交集。
 * 本用例把这条界线一起钉住——防止哪天顺手把"部门"那列也递归了，那会让两个主体列变成同一件事。
 */
class ColumnScopeDeptTreeMatchTest {

    private static final Long ROOT = 100L;
    private static final Long PARENT = 200L;
    private static final Long CHILD = 300L;
    private static final Long UNRELATED = 400L;
    private static final Long ROLE_ID = 900L;
    private static final Long POST_ID = 950L;

    private final ColumnScopeResolver resolver = new ColumnScopeResolver(null, null, null, null,
            new ObjectMapper(), null, null);

    @Test
    void parseRuleShouldCarryTheFifthSubjectColumn() {
        ColumnScopeResolver.ParsedRule rule = resolver.parseRule(row(null, null, "[" + PARENT + "]", null, null));

        assertEquals(List.of(PARENT), rule.deptTreeIds());
        assertEquals(List.of(), rule.deptIds());
    }

    @Test
    void ruleOnParentDeptShouldHitUserInChildDept() {
        ColumnScopeResolver.ParsedRule rule = resolver.parseRule(row(null, null, "[" + PARENT + "]", null, null));

        assertTrue(resolver.matches(rule, userIn(CHILD, List.of(CHILD, PARENT, ROOT))));
    }

    @Test
    void ruleOnParentDeptShouldAlsoHitUserDirectlyInThatParentDept() {
        ColumnScopeResolver.ParsedRule rule = resolver.parseRule(row(null, null, "[" + PARENT + "]", null, null));

        assertTrue(resolver.matches(rule, userIn(PARENT, List.of(PARENT, ROOT))));
    }

    @Test
    void ruleOnChildDeptShouldNotReachUpToUserInParentDept() {
        ColumnScopeResolver.ParsedRule rule = resolver.parseRule(row(null, null, "[" + CHILD + "]", null, null));

        assertFalse(resolver.matches(rule, userIn(PARENT, List.of(PARENT, ROOT))));
    }

    @Test
    void ruleOnDeptTreeShouldMissUserInAnotherBranch() {
        ColumnScopeResolver.ParsedRule rule = resolver.parseRule(row(null, null, "[" + PARENT + "]", null, null));

        assertFalse(resolver.matches(rule, userIn(UNRELATED, List.of(UNRELATED, ROOT))));
    }

    @Test
    void subjectWithoutDeptShouldNeverHitDeptTreeDimension() {
        ColumnScopeResolver.ParsedRule rule = resolver.parseRule(row(null, null, "[" + ROOT + "]", null, null));
        ColumnScopeResolver.UserSubjects noDept = new ColumnScopeResolver.UserSubjects(1L, "nobody",
                List.of(), List.of(), null, null, List.of(), false);

        assertFalse(resolver.matches(rule, noDept));
    }

    @Test
    void plainDeptSubjectShouldStayExactAndNotRecursive() {
        ColumnScopeResolver.ParsedRule rule = resolver.parseRule(row(null, "[" + PARENT + "]", null, null, null));

        assertFalse(resolver.matches(rule, userIn(CHILD, List.of(CHILD, PARENT, ROOT))));
        assertTrue(resolver.matches(rule, userIn(PARENT, List.of(PARENT, ROOT))));
    }

    @Test
    void roleAndPostDimensionsShouldBeUnchanged() {
        ColumnScopeResolver.ParsedRule byRole = resolver.parseRule(row("[" + ROLE_ID + "]", null, null, null, null));
        ColumnScopeResolver.ParsedRule byPost = resolver.parseRule(row(null, null, null, "[" + POST_ID + "]", null));
        ColumnScopeResolver.UserSubjects subject = new ColumnScopeResolver.UserSubjects(1L, "zhangsan",
                List.of(ROLE_ID), List.of(), CHILD, List.of(CHILD, PARENT, ROOT), List.of(), false);

        assertTrue(resolver.matches(byRole, subject));
        assertFalse(resolver.matches(byPost, subject));
    }

    @Test
    void ruleWithoutAnySubjectShouldMatchNobody() {
        ColumnScopeResolver.ParsedRule rule = resolver.parseRule(row(null, null, null, null, null));

        assertFalse(resolver.matches(rule, userIn(CHILD, List.of(CHILD, PARENT, ROOT))));
    }

    private static ColumnScopeResolver.UserSubjects userIn(Long deptId, List<Long> ancestorChain) {
        return new ColumnScopeResolver.UserSubjects(1L, "zhangsan", List.of(), List.of(), deptId,
                ancestorChain, List.of(), false);
    }

    private static PermissionColumnRuleEntity row(String roleIds, String deptIds, String deptTreeIds,
                                                 String postIds, String userIds) {
        PermissionColumnRuleEntity entity = new PermissionColumnRuleEntity();
        entity.setTargetClass("com.ddd4j.application.service.user.dto.SysUserView");
        entity.setAction("READ");
        entity.setRoleIds(roleIds);
        entity.setDeptIds(deptIds);
        entity.setDeptTreeIds(deptTreeIds);
        entity.setPostIds(postIds);
        entity.setUserIds(userIds);
        return entity;
    }
}
