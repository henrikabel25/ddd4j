package com.ddd4j.domain.user.exception;

import com.ddd4j.domain.DomainException;
import lombok.Getter;

import static com.ddd4j.domain.util.ErrorCode.USER_PASSWORD_NULL;

@Getter
public class PasswordNullException extends DomainException {

    public PasswordNullException() {
        super(USER_PASSWORD_NULL);
    }
}
