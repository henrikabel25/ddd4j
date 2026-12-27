package com.ddd4j.domain.post.exception;

import com.ddd4j.domain.DomainException;
import com.ddd4j.domain.util.ErrorCode;

public class PostNotFoundException extends DomainException {

    public PostNotFoundException(Long id) {
        super(ErrorCode.POST_NOT_FOUND, id);
    }
}
