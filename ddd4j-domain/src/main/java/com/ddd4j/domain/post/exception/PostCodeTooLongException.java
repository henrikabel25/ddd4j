package com.ddd4j.domain.post.exception;

import com.ddd4j.domain.DomainException;
import com.ddd4j.domain.util.ErrorCode;

public class PostCodeTooLongException extends DomainException {

    public PostCodeTooLongException(int maxLength) {
        super(ErrorCode.POST_CODE_TOO_LONG, maxLength);
    }
}
