package com.ddd4j.domain.permissionRow.exception;

import com.ddd4j.domain.DomainException;
import com.ddd4j.domain.util.ErrorCode;

public class PermissionScopeTargetClassInvalidException extends DomainException {

    public PermissionScopeTargetClassInvalidException(String targetClass) {
        super(ErrorCode.PERMISSION_SCOPE_TARGET_CLASS_INVALID, targetClass);
    }
}
