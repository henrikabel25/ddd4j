package com.ddd4j.domain.auth.exception;

import com.ddd4j.domain.DomainException;
import com.ddd4j.domain.util.ErrorCode;

public class LoginCryptoKidInvalidException extends DomainException {

    public LoginCryptoKidInvalidException() {
        super(ErrorCode.LOGIN_CRYPTO_KID_INVALID);
    }
}
