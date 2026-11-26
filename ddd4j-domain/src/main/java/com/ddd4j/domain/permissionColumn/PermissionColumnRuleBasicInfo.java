package com.ddd4j.domain.permissionColumn;

import com.ddd4j.domain.permissionColumn.exception.PermissionColumnSubjectDuplicateException;
import com.ddd4j.domain.permissionColumn.exception.PermissionColumnSubjectRequiredException;
import com.ddd4j.domain.permissionColumn.exception.PermissionColumnTargetClassInvalidException;

import java.util.Comparator;
import java.util.List;

public record PermissionColumnRuleBasicInfo(ColumnRuleCoordinate coordinate,
                                           List<Long> roleIds, List<Long> deptIds, List<Long> deptTreeIds,
                                           List<Long> postIds, List<Long> userIds,
                                           ExcludedColumnFields excludedFields) {

    public PermissionColumnRuleBasicInfo {
        if (coordinate == null) {
            throw new PermissionColumnTargetClassInvalidException(null);
        }
        roleIds = normalize(roleIds);
        deptIds = normalize(deptIds);
        deptTreeIds = normalize(deptTreeIds);
        postIds = normalize(postIds);
        userIds = normalize(userIds);
        if (roleIds.isEmpty() && deptIds.isEmpty() && deptTreeIds.isEmpty()
                && postIds.isEmpty() && userIds.isEmpty()) {
            throw new PermissionColumnSubjectRequiredException();
        }
        if (excludedFields == null) {
            excludedFields = coordinate.excludedFields(List.of());
        } else if (!coordinate.targetClass().equals(excludedFields.targetClass())) {
            throw new PermissionColumnTargetClassInvalidException(excludedFields.targetClass());
        }
    }

    public static PermissionColumnRuleBasicInfo of(String targetClass, String rawAction,
                                                   List<Long> roleIds, List<Long> deptIds, List<Long> deptTreeIds,
                                                   List<Long> postIds, List<Long> userIds,
                                                   List<String> excludedFields) {
        ColumnRuleCoordinate coordinate = ColumnRuleCoordinate.of(targetClass, rawAction);
        return new PermissionColumnRuleBasicInfo(coordinate, roleIds, deptIds, deptTreeIds, postIds, userIds,
                coordinate.excludedFields(excludedFields));
    }

    public String targetClass() {
        return coordinate.targetClass();
    }

    public ColumnRuleAction action() {
        return coordinate.action();
    }

    public List<String> excludedFieldNames() {
        return excludedFields.fields();
    }

    public String subjectKey() {
        return subjectKeyOf(roleIds, deptIds, deptTreeIds, postIds, userIds);
    }

    public static String subjectKeyOf(List<Long> roleIds, List<Long> deptIds, List<Long> deptTreeIds,
                                      List<Long> postIds, List<Long> userIds) {
        return "role:" + joined(roleIds)
                + "|dept:" + joined(deptIds)
                + "|deptTree:" + joined(deptTreeIds)
                + "|post:" + joined(postIds)
                + "|user:" + joined(userIds);
    }

    private static String joined(List<Long> ids) {
        return ids == null ? "" : ids.stream().sorted().map(String::valueOf).reduce((a, b) -> a + "," + b).orElse("");
    }

    private static List<Long> normalize(List<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }
        List<Long> sorted = ids.stream().sorted(Comparator.nullsFirst(Comparator.naturalOrder())).toList();
        if (sorted.stream().distinct().toList().size() != ids.size()) {
            throw new PermissionColumnSubjectDuplicateException();
        }
        return sorted;
    }
}
