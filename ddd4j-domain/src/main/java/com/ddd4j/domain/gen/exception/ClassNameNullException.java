package com.ddd4j.domain.gen.exception;

import com.ddd4j.domain.DomainException;
import com.ddd4j.domain.util.ErrorCode;

public class ClassNameNullException extends DomainException {

    public ClassNameNullException() {
        super(ErrorCode.GEN_INFO_CLASS_NAME_NULL);
    }
}
