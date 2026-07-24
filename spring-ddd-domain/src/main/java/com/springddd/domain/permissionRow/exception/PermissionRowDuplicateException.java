package com.springddd.domain.permissionRow.exception;

import com.springddd.domain.DomainException;
import com.springddd.domain.util.ErrorCode;

public class PermissionRowDuplicateException extends DomainException {

    public PermissionRowDuplicateException() {
        super(ErrorCode.PERMISSION_ROW_DUPLICATE);
    }
}
