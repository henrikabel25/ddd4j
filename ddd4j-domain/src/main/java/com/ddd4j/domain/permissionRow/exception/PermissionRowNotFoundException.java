package com.ddd4j.domain.permissionRow.exception;

import com.ddd4j.domain.DomainException;
import com.ddd4j.domain.util.ErrorCode;

public class PermissionRowNotFoundException extends DomainException {

    public PermissionRowNotFoundException() {
        super(ErrorCode.PERMISSION_ROW_NOT_FOUND);
    }
}
