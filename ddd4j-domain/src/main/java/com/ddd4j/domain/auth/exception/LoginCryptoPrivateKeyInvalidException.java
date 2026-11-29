package com.ddd4j.domain.auth.exception;

import com.ddd4j.domain.DomainException;
import com.ddd4j.domain.util.ErrorCode;

public class LoginCryptoPrivateKeyInvalidException extends DomainException {

    public LoginCryptoPrivateKeyInvalidException() {
        super(ErrorCode.LOGIN_CRYPTO_PRIVATE_KEY_INVALID);
    }
}
