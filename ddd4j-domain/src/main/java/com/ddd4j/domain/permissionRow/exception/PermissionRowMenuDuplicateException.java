package com.ddd4j.domain.permissionRow.exception;

import com.ddd4j.domain.DomainException;
import com.ddd4j.domain.util.ErrorCode;

public class PermissionRowMenuDuplicateException extends DomainException {

    public PermissionRowMenuDuplicateException() {
        super(ErrorCode.PERMISSION_ROW_MENU_DUPLICATE);
    }
}
