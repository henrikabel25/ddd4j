package com.ddd4j.domain.post.exception;

import com.ddd4j.domain.DomainException;
import com.ddd4j.domain.util.ErrorCode;

public class PostCodeNullException extends DomainException {

    public PostCodeNullException() {
        super(ErrorCode.POST_CODE_NULL);
    }
}
