package com.ddd4j.domain.menu.exception;

import com.ddd4j.domain.DomainException;
import com.ddd4j.domain.util.ErrorCode;

public class MenuIconNullException extends DomainException {

    public MenuIconNullException() {
        super(ErrorCode.MENU_ICON_NULL);
    }
}
