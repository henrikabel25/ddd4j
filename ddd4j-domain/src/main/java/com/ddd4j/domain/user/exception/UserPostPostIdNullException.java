package com.ddd4j.domain.user.exception;

import com.ddd4j.domain.DomainException;
import com.ddd4j.domain.util.ErrorCode;

public class UserPostPostIdNullException extends DomainException {

    public UserPostPostIdNullException() {
        super(ErrorCode.USER_POST_POST_ID_NULL);
    }
}
