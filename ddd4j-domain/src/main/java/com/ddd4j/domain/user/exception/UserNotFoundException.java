package com.ddd4j.domain.user.exception;

import com.ddd4j.domain.DomainException;
import com.ddd4j.domain.util.ErrorCode;
import lombok.Getter;

@Getter
public class UserNotFoundException extends DomainException {

    public UserNotFoundException(Long userId) {
        super(ErrorCode.USER_NOT_FOUND, userId);
    }
}
