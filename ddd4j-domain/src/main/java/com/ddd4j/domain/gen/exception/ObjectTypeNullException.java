package com.ddd4j.domain.gen.exception;

import com.ddd4j.domain.DomainException;
import com.ddd4j.domain.util.ErrorCode;

public class ObjectTypeNullException extends DomainException {

    public ObjectTypeNullException() {
        super(ErrorCode.GEN_AGGREGATE_OBJECT_TYPE_NULL);
    }
}
