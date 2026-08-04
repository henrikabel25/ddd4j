package com.ddd4j.domain.gen.exception;

import com.ddd4j.domain.DomainException;
import com.ddd4j.domain.util.ErrorCode;

public class ObjectNameNullException extends DomainException {

    public ObjectNameNullException() {
        super(ErrorCode.GEN_AGGREGATE_OBJECT_NAME_NULL);
    }
}
