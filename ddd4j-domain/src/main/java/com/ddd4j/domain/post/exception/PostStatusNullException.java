package com.ddd4j.domain.post.exception;

import com.ddd4j.domain.DomainException;
import com.ddd4j.domain.util.ErrorCode;

public class PostStatusNullException extends DomainException {

    public PostStatusNullException() {
        super(ErrorCode.POST_STATUS_NULL);
    }
}
