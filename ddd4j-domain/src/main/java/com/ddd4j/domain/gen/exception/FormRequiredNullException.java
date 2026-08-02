package com.ddd4j.domain.gen.exception;

import com.ddd4j.domain.DomainException;
import com.ddd4j.domain.util.ErrorCode;

public class FormRequiredNullException extends DomainException {

    public FormRequiredNullException() {
        super(ErrorCode.GEN_INFO_FORM_REQUIRED_NULL);
    }
}
