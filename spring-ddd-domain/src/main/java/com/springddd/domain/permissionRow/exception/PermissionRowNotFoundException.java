package com.springddd.domain.permissionRow.exception;

import com.springddd.domain.DomainException;
import com.springddd.domain.util.ErrorCode;

public class PermissionRowNotFoundException extends DomainException {

    public PermissionRowNotFoundException() {
        super(ErrorCode.PERMISSION_ROW_NOT_FOUND);
    }
}
