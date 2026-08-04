package com.ddd4j.domain.menu.exception;

import com.ddd4j.domain.DomainException;
import com.ddd4j.domain.util.ErrorCode;

public class MenuPermissionDeniedException extends DomainException {

    public MenuPermissionDeniedException() {
        super(ErrorCode.MENU_PERMISSION_DENIED);
    }
}
