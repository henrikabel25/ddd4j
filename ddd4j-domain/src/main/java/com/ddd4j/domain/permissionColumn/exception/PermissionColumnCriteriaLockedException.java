package com.ddd4j.domain.permissionColumn.exception;

import com.ddd4j.domain.DomainException;
import com.ddd4j.domain.util.ErrorCode;

public class PermissionColumnCriteriaLockedException extends DomainException {

    private final String field;

    public PermissionColumnCriteriaLockedException(String field) {
        super(ErrorCode.PERMISSION_COLUMN_CRITERIA_LOCKED, field);
        this.field = field;
    }

    public String getField() {
        return field;
    }
}
