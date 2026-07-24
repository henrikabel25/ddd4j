package com.springddd.domain.permissionRow.exception;

import com.springddd.domain.DomainException;
import com.springddd.domain.util.ErrorCode;

public class PermissionRowScopeDuplicateException extends DomainException {

    public PermissionRowScopeDuplicateException() {
        super(ErrorCode.PERMISSION_ROW_SCOPE_DUPLICATE);
    }
}
