package com.ddd4j.domain.permissionColumn.exception;

import com.ddd4j.domain.DomainException;
import com.ddd4j.domain.util.ErrorCode;

public class PermissionColumnFieldLockedException extends DomainException {

    private final String field;

    public PermissionColumnFieldLockedException(String field) {
        super(ErrorCode.PERMISSION_COLUMN_FIELD_LOCKED, field);
        this.field = field;
    }

    public String getField() {
        return field;
    }
}
