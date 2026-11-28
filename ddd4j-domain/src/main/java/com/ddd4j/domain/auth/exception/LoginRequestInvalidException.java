package com.ddd4j.domain.auth.exception;

import com.ddd4j.domain.DomainException;
import com.ddd4j.domain.util.ErrorCode;
import lombok.Getter;

@Getter
public class LoginRequestInvalidException extends DomainException {

    public LoginRequestInvalidException() {
        super(ErrorCode.LOGIN_REQUEST_INVALID);
    }
}
