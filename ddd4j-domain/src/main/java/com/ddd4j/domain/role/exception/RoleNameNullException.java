package com.ddd4j.domain.role.exception;

import com.ddd4j.domain.DomainException;
import com.ddd4j.domain.util.ErrorCode;
import lombok.Getter;

@Getter
public class RoleNameNullException extends DomainException {

    public RoleNameNullException() {
        super(ErrorCode.ROLE_NAME_NULL);
    }
}
