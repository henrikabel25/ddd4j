package com.springddd.domain.permissionRow.exception;

import com.springddd.domain.DomainException;
import com.springddd.domain.util.ErrorCode;

public class PermissionRowMenuDuplicateException extends DomainException {

    public PermissionRowMenuDuplicateException() {
        super(ErrorCode.PERMISSION_ROW_MENU_DUPLICATE);
    }
}
