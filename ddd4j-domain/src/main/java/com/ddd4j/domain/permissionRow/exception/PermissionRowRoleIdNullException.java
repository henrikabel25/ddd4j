package com.ddd4j.domain.permissionRow.exception;

import com.ddd4j.domain.DomainException;
import com.ddd4j.domain.util.ErrorCode;

public class PermissionRowRoleIdNullException extends DomainException {

    public PermissionRowRoleIdNullException() {
        super(ErrorCode.PERMISSION_ROW_ROLE_ID_NULL);
    }
}
