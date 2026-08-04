package com.ddd4j.domain.post.exception;

import com.ddd4j.domain.DomainException;
import com.ddd4j.domain.util.ErrorCode;

public class PostNameNullException extends DomainException {

    public PostNameNullException() {
        super(ErrorCode.POST_NAME_NULL);
    }
}
