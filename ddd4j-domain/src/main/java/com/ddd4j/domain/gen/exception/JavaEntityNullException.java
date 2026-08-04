package com.ddd4j.domain.gen.exception;

import com.ddd4j.domain.DomainException;
import com.ddd4j.domain.util.ErrorCode;

public class JavaEntityNullException extends DomainException {

    public JavaEntityNullException() {
        super(ErrorCode.GEN_INFO_JAVA_ENTITY_NULL);
    }
}
