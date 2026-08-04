package com.ddd4j.domain.role.exception;

import com.ddd4j.domain.DomainException;
import com.ddd4j.domain.util.ErrorCode;

public class RoleIdNullException extends DomainException {

    public RoleIdNullException() {
        super(ErrorCode.ROLE_ID_NULL);
    }
}
