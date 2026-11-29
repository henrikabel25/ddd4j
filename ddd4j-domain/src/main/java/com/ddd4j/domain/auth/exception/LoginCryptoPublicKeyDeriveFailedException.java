package com.ddd4j.domain.auth.exception;

import com.ddd4j.domain.DomainException;
import com.ddd4j.domain.util.ErrorCode;

public class LoginCryptoPublicKeyDeriveFailedException extends DomainException {

    public LoginCryptoPublicKeyDeriveFailedException() {
        super(ErrorCode.LOGIN_CRYPTO_PUBLIC_KEY_DERIVE_FAILED);
    }
}
