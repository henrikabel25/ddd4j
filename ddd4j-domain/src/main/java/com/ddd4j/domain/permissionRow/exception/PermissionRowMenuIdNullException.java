package com.ddd4j.domain.permissionRow.exception;

import com.ddd4j.domain.DomainException;
import com.ddd4j.domain.util.ErrorCode;

public class PermissionRowMenuIdNullException extends DomainException {

    public PermissionRowMenuIdNullException() {
        super(ErrorCode.PERMISSION_ROW_MENU_ID_NULL);
    }
}
