package com.ddd4j.domain.permissionColumn.exception;

import com.ddd4j.domain.DomainException;
import com.ddd4j.domain.util.ErrorCode;

public class PermissionColumnExcludedFieldUnknownException extends DomainException {

    public PermissionColumnExcludedFieldUnknownException(String field, String targetClass) {
        super(ErrorCode.PERMISSION_COLUMN_EXCLUDED_FIELD_UNKNOWN, field, targetClass);
    }
}
