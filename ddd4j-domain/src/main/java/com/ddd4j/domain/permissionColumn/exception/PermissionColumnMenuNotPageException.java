package com.ddd4j.domain.permissionColumn.exception;

import com.ddd4j.domain.DomainException;
import com.ddd4j.domain.util.ErrorCode;

public class PermissionColumnMenuNotPageException extends DomainException {

    public PermissionColumnMenuNotPageException() {
        super(ErrorCode.PERMISSION_COLUMN_MENU_NOT_PAGE);
    }
}
