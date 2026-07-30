package com.springddd.domain.permissionRow.exception;

import com.springddd.domain.DomainException;
import com.springddd.domain.util.ErrorCode;

public class PermissionRowVersionConflictException extends DomainException {

    public PermissionRowVersionConflictException() {
        super(ErrorCode.PERMISSION_ROW_VERSION_CONFLICT);
    }
}
