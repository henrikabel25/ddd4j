package com.ddd4j.domain.user.exception;

import com.ddd4j.domain.DomainException;
import com.ddd4j.domain.util.ErrorCode;
import lombok.Getter;

@Getter
public class UsernameException extends DomainException {

    public UsernameException() {
        super(ErrorCode.USER_NAME_NULL);
    }
}
