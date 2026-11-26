package com.ddd4j.domain.permissionColumn.exception;

import com.ddd4j.domain.DomainException;
import com.ddd4j.domain.util.ErrorCode;

public class PermissionColumnTargetClassInvalidException extends DomainException {

    public PermissionColumnTargetClassInvalidException(String targetClass) {
        super(ErrorCode.PERMISSION_COLUMN_TARGET_CLASS_INVALID, targetClass);
    }
}
