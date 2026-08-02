package com.ddd4j.domain.gen.exception;

import com.ddd4j.domain.DomainException;
import com.ddd4j.domain.util.ErrorCode;

public class TemplateNameNullException extends DomainException {

    public TemplateNameNullException() {
        super(ErrorCode.GEN_TEMPLATE_NAME_NULL);
    }
}
