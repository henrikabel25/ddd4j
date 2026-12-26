package com.ddd4j.domain.request.exception;

import com.ddd4j.domain.DomainException;
import com.ddd4j.domain.util.ErrorCode;

public class RequestIdDuplicateException extends DomainException {

    public RequestIdDuplicateException(String usedApi) {
        super(ErrorCode.REQUEST_ID_DUPLICATE, usedApi == null ? "unknown" : usedApi);
    }
}
