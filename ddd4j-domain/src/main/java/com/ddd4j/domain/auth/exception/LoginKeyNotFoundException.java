package com.ddd4j.domain.auth.exception;

import com.ddd4j.domain.DomainException;
import com.ddd4j.domain.util.ErrorCode;
import lombok.Getter;

@Getter
public class LoginKeyNotFoundException extends DomainException {

    public LoginKeyNotFoundException() {
        super(ErrorCode.LOGIN_KEY_NOT_FOUND);
    }
}
