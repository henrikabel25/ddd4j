package com.ddd4j.domain.permissionRow.exception;

import com.ddd4j.domain.DomainException;
import com.ddd4j.domain.util.ErrorCode;

public class PermissionRowDuplicateException extends DomainException {

    public PermissionRowDuplicateException() {
        super(ErrorCode.PERMISSION_ROW_DUPLICATE);
    }
}
