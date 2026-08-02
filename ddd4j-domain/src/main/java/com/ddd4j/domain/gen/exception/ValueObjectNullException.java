package com.ddd4j.domain.gen.exception;

import com.ddd4j.domain.DomainException;
import com.ddd4j.domain.util.ErrorCode;

public class ValueObjectNullException extends DomainException {

    public ValueObjectNullException() {
        super(ErrorCode.GEN_INFO_VALUE_OBJECT_NULL);
    }
}
