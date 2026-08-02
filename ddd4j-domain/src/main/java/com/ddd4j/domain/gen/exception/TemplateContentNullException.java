package com.ddd4j.domain.gen.exception;

import com.ddd4j.domain.DomainException;
import com.ddd4j.domain.util.ErrorCode;

public class TemplateContentNullException extends DomainException {

    public TemplateContentNullException() {
        super(ErrorCode.GEN_TEMPLATE_CONTENT_NULL);
    }
}
