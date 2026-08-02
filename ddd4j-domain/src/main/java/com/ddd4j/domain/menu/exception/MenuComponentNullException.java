package com.ddd4j.domain.menu.exception;

import com.ddd4j.domain.DomainException;

import static com.ddd4j.domain.util.ErrorCode.MENU_COMPONENT_NULL;

public class MenuComponentNullException extends DomainException {

    public MenuComponentNullException() {
        super(MENU_COMPONENT_NULL);
    }
}
