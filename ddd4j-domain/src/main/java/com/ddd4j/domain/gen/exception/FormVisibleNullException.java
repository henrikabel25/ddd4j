package com.ddd4j.domain.gen.exception;

import com.ddd4j.domain.DomainException;
import com.ddd4j.domain.util.ErrorCode;

public class FormVisibleNullException extends DomainException {

    public FormVisibleNullException() {
        super(ErrorCode.GEN_INFO_FORM_VISIBLE_NULL);
    }
}