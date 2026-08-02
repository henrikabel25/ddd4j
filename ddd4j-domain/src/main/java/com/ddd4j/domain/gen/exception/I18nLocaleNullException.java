package com.ddd4j.domain.gen.exception;

import com.ddd4j.domain.DomainException;
import com.ddd4j.domain.util.ErrorCode;

public class I18nLocaleNullException extends DomainException {

    public I18nLocaleNullException() {
        super(ErrorCode.GEN_I18N_LOCALE_NULL);
    }
}
