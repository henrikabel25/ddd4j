package com.springddd.domain.permissionRow.exception;

import com.springddd.domain.DomainException;
import com.springddd.domain.util.ErrorCode;

public class PermissionRowRoleIdNullException extends DomainException {

    public PermissionRowRoleIdNullException() {
        super(ErrorCode.PERMISSION_ROW_ROLE_ID_NULL);
    }
}
