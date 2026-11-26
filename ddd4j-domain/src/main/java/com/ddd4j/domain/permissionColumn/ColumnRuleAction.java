package com.ddd4j.domain.permissionColumn;

import com.ddd4j.domain.permissionColumn.exception.PermissionColumnActionInvalidException;

public enum ColumnRuleAction {

    READ,
    CREATE,
    UPDATE;

    public static ColumnRuleAction from(String raw) {
        if (raw != null) {
            String trimmed = raw.trim();
            for (ColumnRuleAction action : values()) {
                if (action.name().equalsIgnoreCase(trimmed)) {
                    return action;
                }
            }
        }
        throw new PermissionColumnActionInvalidException(raw);
    }
}
