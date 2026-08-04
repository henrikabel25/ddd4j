package com.ddd4j.domain.permissionColumn.exception;

import com.ddd4j.domain.DomainException;
import com.ddd4j.domain.util.ErrorCode;

public class PermissionColumnNotFoundException extends DomainException {

    public PermissionColumnNotFoundException() {
        super(ErrorCode.PERMISSION_COLUMN_NOT_FOUND);
    }
}
