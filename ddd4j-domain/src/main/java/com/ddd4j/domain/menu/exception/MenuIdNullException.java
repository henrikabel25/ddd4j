package com.ddd4j.domain.menu.exception;

import com.ddd4j.domain.DomainException;
import com.ddd4j.domain.util.ErrorCode;

public class MenuIdNullException extends DomainException {

    public MenuIdNullException() {
        super(ErrorCode.MENU_ID_NULL);
    }
}
