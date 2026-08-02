package com.ddd4j.domain.role.exception;

import com.ddd4j.domain.DomainException;
import com.ddd4j.domain.util.ErrorCode;

public class RoleCodeNullException extends DomainException {

    public RoleCodeNullException() {
        super(ErrorCode.ROLE_CODE_NULL);
    }
}
