package com.ddd4j.domain.permissionRow.exception;

import com.ddd4j.domain.DomainException;
import com.ddd4j.domain.util.ErrorCode;

public class PermissionRowVersionConflictException extends DomainException {

    public PermissionRowVersionConflictException() {
        super(ErrorCode.PERMISSION_ROW_VERSION_CONFLICT);
    }
}
