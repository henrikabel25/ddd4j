package com.ddd4j.domain.role.exception;

import com.ddd4j.domain.DomainException;
import com.ddd4j.domain.util.ErrorCode;

public class LastOwnerProtectionException extends DomainException {

    public LastOwnerProtectionException() {
        super(ErrorCode.ROLE_LAST_OWNER);
    }
}
