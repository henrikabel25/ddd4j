package com.ddd4j.domain.role.exception;

import com.ddd4j.domain.DomainException;
import com.ddd4j.domain.util.ErrorCode;
import lombok.Getter;

@Getter
public class RoleStatusNullException extends DomainException {

    public RoleStatusNullException() {
        super(ErrorCode.ROLE_STATUS_NULL);
    }
}