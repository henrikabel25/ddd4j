package com.ddd4j.domain.menu.exception;

import com.ddd4j.domain.DomainException;
import static com.ddd4j.domain.util.ErrorCode.MENU_PERMISSION_NULL;

public class MenuPermissionNullException extends DomainException {

    public MenuPermissionNullException() {
        super(MENU_PERMISSION_NULL);
    }
}
