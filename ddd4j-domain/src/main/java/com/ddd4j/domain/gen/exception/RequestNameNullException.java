package com.ddd4j.domain.gen.exception;

import com.ddd4j.domain.DomainException;
import com.ddd4j.domain.util.ErrorCode;

public class RequestNameNullException extends DomainException {

    public RequestNameNullException() {
        super(ErrorCode.GEN_INFO_REQUEST_NAME_NULL);
    }
}
