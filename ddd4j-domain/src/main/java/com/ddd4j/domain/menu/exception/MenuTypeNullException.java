package com.ddd4j.domain.menu.exception;

import com.ddd4j.domain.DomainException;

import static com.ddd4j.domain.util.ErrorCode.MENU_TYPE_NULL;

public class MenuTypeNullException extends DomainException {

    public MenuTypeNullException() {
        super(MENU_TYPE_NULL);
    }
}
