package com.ddd4j.domain.gen.exception;

import com.ddd4j.domain.DomainException;
import com.ddd4j.domain.util.ErrorCode;

public class TypeScriptTypeNullException extends DomainException {

    public TypeScriptTypeNullException() {
        super(ErrorCode.GEN_BIND_TYPESCRIPT_TYPE_NULL);
    }
}
