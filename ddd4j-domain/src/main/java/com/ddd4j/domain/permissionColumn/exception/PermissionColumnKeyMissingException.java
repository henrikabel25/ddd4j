package com.ddd4j.domain.permissionColumn.exception;

import com.ddd4j.domain.DomainException;
import com.ddd4j.domain.util.ErrorCode;

public class PermissionColumnKeyMissingException extends DomainException {

    public PermissionColumnKeyMissingException() {
        super(ErrorCode.PERMISSION_COLUMN_KEY_MISSING);
    }

    public PermissionColumnKeyMissingException(String commandType) {
        super(ErrorCode.PERMISSION_COLUMN_KEY_MISSING, commandType);
    }
}
