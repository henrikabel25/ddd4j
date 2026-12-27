package com.ddd4j.domain.post.exception;

import com.ddd4j.domain.DomainException;
import com.ddd4j.domain.util.ErrorCode;

public class PostNameTooLongException extends DomainException {

    public PostNameTooLongException(int maxLength) {
        super(ErrorCode.POST_NAME_TOO_LONG, maxLength);
    }
}
