package com.ddd4j.domain.menu.exception;

import com.ddd4j.domain.DomainException;
import com.ddd4j.domain.util.ErrorCode;

public class MenuPathNullException extends DomainException {

    public MenuPathNullException() {
        super(ErrorCode.MENU_PATH_NULL);
    }
}
