package com.ddd4j.domain.gen.exception;

import com.ddd4j.domain.DomainException;
import com.ddd4j.domain.util.ErrorCode;

public class ComponentTypeNullException extends DomainException {

    public ComponentTypeNullException() {
        super(ErrorCode.GEN_BIND_COMPONENT_TYPE_NULL);
    }
}
