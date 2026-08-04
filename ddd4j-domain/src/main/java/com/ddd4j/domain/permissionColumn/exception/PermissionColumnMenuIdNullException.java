package com.ddd4j.domain.permissionColumn.exception;

import com.ddd4j.domain.DomainException;
import com.ddd4j.domain.util.ErrorCode;

public class PermissionColumnMenuIdNullException extends DomainException {

    public PermissionColumnMenuIdNullException() {
        super(ErrorCode.PERMISSION_COLUMN_MENU_ID_NULL);
    }
}
