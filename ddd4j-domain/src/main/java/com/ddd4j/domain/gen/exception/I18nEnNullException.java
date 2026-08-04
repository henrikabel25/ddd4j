package com.ddd4j.domain.gen.exception;

import com.ddd4j.domain.DomainException;
import com.ddd4j.domain.util.ErrorCode;

public class I18nEnNullException extends DomainException {

    public I18nEnNullException() {
        super(ErrorCode.GEN_I18N_EN_NULL);
    }
}
