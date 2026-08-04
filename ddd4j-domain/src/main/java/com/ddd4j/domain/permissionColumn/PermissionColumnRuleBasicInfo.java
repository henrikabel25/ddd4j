package com.ddd4j.domain.permissionColumn;

import com.ddd4j.domain.permissionColumn.exception.PermissionColumnFieldRuleKeyNullException;
import com.ddd4j.domain.permissionColumn.exception.PermissionColumnMenuIdNullException;
import com.ddd4j.domain.permissionColumn.exception.PermissionColumnSubjectDuplicateException;
import com.ddd4j.domain.permissionColumn.exception.PermissionColumnSubjectRequiredException;

import java.util.List;

/**
 * 列权限规则基本信息：按钮菜单 + 四类授权主体（行内并集）+ 字段白名单。
 * 四个主体集合至少一个非空（不允许"无主体的规则"）；同维度内主体 ID 不允许重复。
 * 字段白名单空数组 = 匹配主体无任何可见字段（与"无规则=全部可见"严格区分）。
 */
public record PermissionColumnRuleBasicInfo(Long menuId, List<Long> roleIds, List<Long> deptIds,
                                            List<Long> postIds, List<Long> userIds,
                                            List<FieldRule> fieldRules) {

    public PermissionColumnRuleBasicInfo {
        if (menuId == null) {
            throw new PermissionColumnMenuIdNullException();
        }
        roleIds = normalize(roleIds);
        deptIds = normalize(deptIds);
        postIds = normalize(postIds);
        userIds = normalize(userIds);
        if (roleIds.isEmpty() && deptIds.isEmpty() && postIds.isEmpty() && userIds.isEmpty()) {
            throw new PermissionColumnSubjectRequiredException();
        }
        fieldRules = fieldRules == null ? List.of() : List.copyOf(fieldRules);
    }

    private static List<Long> normalize(List<Long> ids) {
        List<Long> normalized = ids == null ? List.of() : List.copyOf(ids);
        if (normalized.stream().distinct().count() != normalized.size()) {
            throw new PermissionColumnSubjectDuplicateException();
        }
        return normalized;
    }

    /**
     * 字段白名单条目：key 为响应字段名，label 为展示名（空时默认同 key）。
     */
    public record FieldRule(String key, String label) {

        public FieldRule {
            if (key == null || key.isBlank()) {
                throw new PermissionColumnFieldRuleKeyNullException();
            }
            if (label == null || label.isBlank()) {
                label = key;
            }
        }
    }
}
