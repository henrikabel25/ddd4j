package com.springddd.domain.permissionRow.exception;

import com.springddd.domain.DomainException;
import com.springddd.domain.util.ErrorCode;

public class PermissionRowMenuIdNullException extends DomainException {

    public PermissionRowMenuIdNullException() {
        super(ErrorCode.PERMISSION_ROW_MENU_ID_NULL);
    }
}
