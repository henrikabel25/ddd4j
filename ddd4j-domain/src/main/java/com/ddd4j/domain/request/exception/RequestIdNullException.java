package com.ddd4j.domain.request.exception;

import com.ddd4j.domain.DomainException;
import com.ddd4j.domain.util.ErrorCode;

public class RequestIdNullException extends DomainException {

    public RequestIdNullException() {
        super(ErrorCode.REQUEST_ID_NULL);
    }
}
