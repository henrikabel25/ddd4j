package com.ddd4j.domain.user.exception;

import com.ddd4j.domain.DomainException;
import com.ddd4j.domain.util.ErrorCode;

public class UserPostUserIdNullException extends DomainException {

    public UserPostUserIdNullException() {
        super(ErrorCode.USER_POST_USER_ID_NULL);
    }
}
