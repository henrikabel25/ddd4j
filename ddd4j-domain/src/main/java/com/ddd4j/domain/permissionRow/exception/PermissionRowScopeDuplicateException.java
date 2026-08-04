package com.ddd4j.domain.permissionRow.exception;

import com.ddd4j.domain.DomainException;
import com.ddd4j.domain.util.ErrorCode;

public class PermissionRowScopeDuplicateException extends DomainException {

    public PermissionRowScopeDuplicateException() {
        super(ErrorCode.PERMISSION_ROW_SCOPE_DUPLICATE);
    }
}
