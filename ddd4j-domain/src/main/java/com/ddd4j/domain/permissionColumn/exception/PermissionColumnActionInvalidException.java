package com.ddd4j.domain.permissionColumn.exception;

import com.ddd4j.domain.DomainException;
import com.ddd4j.domain.util.ErrorCode;

public class PermissionColumnActionInvalidException extends DomainException {

    public PermissionColumnActionInvalidException(String action) {
        super(ErrorCode.PERMISSION_COLUMN_ACTION_INVALID, action);
    }
}
