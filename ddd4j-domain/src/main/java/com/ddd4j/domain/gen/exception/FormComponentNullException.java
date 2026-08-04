package com.ddd4j.domain.gen.exception;

import com.ddd4j.domain.DomainException;
import com.ddd4j.domain.util.ErrorCode;

public class FormComponentNullException extends DomainException {

    public FormComponentNullException() {
        super(ErrorCode.GEN_INFO_FORM_COMPONENT_NULL);
    }
}