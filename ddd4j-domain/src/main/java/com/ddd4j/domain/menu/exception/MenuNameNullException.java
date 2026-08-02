package com.ddd4j.domain.menu.exception;

import com.ddd4j.domain.DomainException;
import com.ddd4j.domain.util.ErrorCode;

public class MenuNameNullException extends DomainException {

    public MenuNameNullException() {
        super(ErrorCode.MENU_NAME_NULL);
    }
}
