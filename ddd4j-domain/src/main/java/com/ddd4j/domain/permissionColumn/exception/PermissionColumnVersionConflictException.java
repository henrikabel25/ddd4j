package com.ddd4j.domain.permissionColumn.exception;

import com.ddd4j.domain.DomainException;
import com.ddd4j.domain.util.ErrorCode;

public class PermissionColumnVersionConflictException extends DomainException {

    public PermissionColumnVersionConflictException() {
        super(ErrorCode.PERMISSION_COLUMN_VERSION_CONFLICT);
    }
}
