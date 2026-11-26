package com.ddd4j.domain.role.exception;

import com.ddd4j.domain.DomainException;
import com.ddd4j.domain.util.ErrorCode;

public class LastOwnerProtectionException extends DomainException {

    private static final String MESSAGE_KEY = "error.role.lastOwner";

    public LastOwnerProtectionException() {
        super(ErrorCode.MENU_PERMISSION_DENIED);
    }

    @Override
    public String getMessageKey() {
        return MESSAGE_KEY;
    }
}
