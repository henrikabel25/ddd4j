package com.ddd4j.domain.permissionRow.exception;

import com.ddd4j.domain.DomainException;
import com.ddd4j.domain.util.ErrorCode;

public class PermissionRowScopeNotAllowedException extends DomainException {

    public PermissionRowScopeNotAllowedException() {
        super(ErrorCode.PERMISSION_ROW_SCOPE_NOT_ALLOWED);
    }
}
