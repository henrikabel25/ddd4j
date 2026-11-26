package com.ddd4j.domain.permissionColumn.exception;

import com.ddd4j.domain.DomainException;
import com.ddd4j.domain.util.ErrorCode;

public class PermissionColumnCriteriaLockedException extends DomainException {

    private static final String MESSAGE_KEY = "error.permissionColumn.criteriaFieldLocked";

    private final String field;

    public PermissionColumnCriteriaLockedException(String field) {
        super(ErrorCode.MENU_PERMISSION_DENIED, field);
        this.field = field;
    }

    public String getField() {
        return field;
    }

    @Override
    public String getMessageKey() {
        return MESSAGE_KEY;
    }
}
