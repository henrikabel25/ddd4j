package com.ddd4j.domain.gen.exception;

import com.ddd4j.domain.DomainException;
import com.ddd4j.domain.util.ErrorCode;

public class VisibleNullException extends DomainException {

    public VisibleNullException() {
        super(ErrorCode.GEN_INFO_VISIBLE_NULL);
    }
}
