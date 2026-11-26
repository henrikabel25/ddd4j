package com.ddd4j.domain.permissionColumn;

import com.ddd4j.domain.permissionColumn.exception.PermissionColumnActionInvalidException;
import com.ddd4j.domain.permissionColumn.exception.PermissionColumnTargetClassInvalidException;

import java.util.List;
import java.util.Set;

public record ColumnRuleCoordinate(String targetClass, ColumnRuleAction action) {

    public ColumnRuleCoordinate {
        targetClass = requireClassName(targetClass);
        if (action == null) {
            throw new PermissionColumnActionInvalidException(null);
        }
    }

    public static ColumnRuleCoordinate of(String targetClass, String rawAction) {
        return new ColumnRuleCoordinate(targetClass, ColumnRuleAction.from(rawAction));
    }

    public ColumnRuleCoordinate requireKnownIn(Set<String> knownClasses) {
        if (knownClasses == null || !knownClasses.contains(targetClass)) {
            throw new PermissionColumnTargetClassInvalidException(targetClass);
        }
        return this;
    }

    public ExcludedColumnFields excludedFields(List<String> fields) {
        return new ExcludedColumnFields(targetClass, fields);
    }

    public static String requireClassName(String rawClassName) {
        if (rawClassName == null || rawClassName.isBlank()) {
            throw new PermissionColumnTargetClassInvalidException(rawClassName);
        }
        String className = rawClassName.trim();
        if (className.chars().anyMatch(Character::isWhitespace)
                || className.indexOf('<') >= 0 || className.indexOf('[') >= 0) {
            throw new PermissionColumnTargetClassInvalidException(className);
        }
        return className;
    }
}
