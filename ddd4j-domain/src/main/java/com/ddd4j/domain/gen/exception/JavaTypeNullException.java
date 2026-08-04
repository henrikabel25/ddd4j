package com.ddd4j.domain.gen.exception;

import com.ddd4j.domain.DomainException;
import com.ddd4j.domain.util.ErrorCode;

public class JavaTypeNullException extends DomainException {

    public JavaTypeNullException() {
        super(ErrorCode.GEN_INFO_JAVA_TYPE_NULL);
    }
}
