package com.ddd4j.domain.permissionColumn.exception;

import com.ddd4j.domain.DomainException;
import com.ddd4j.domain.util.ErrorCode;

public class PermissionColumnNewFieldUnconfirmedException extends DomainException {

    public PermissionColumnNewFieldUnconfirmedException(String field, String targetClass) {
        super(ErrorCode.PERMISSION_COLUMN_NEW_FIELD_UNCONFIRMED, field, targetClass);
    }
}
