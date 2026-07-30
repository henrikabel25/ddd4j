package com.springddd.domain.permissionRow.exception;

import com.springddd.domain.DomainException;
import com.springddd.domain.util.ErrorCode;

public class PermissionRowScopeNotAllowedException extends DomainException {

    public PermissionRowScopeNotAllowedException() {
        super(ErrorCode.PERMISSION_ROW_SCOPE_NOT_ALLOWED);
    }
}
