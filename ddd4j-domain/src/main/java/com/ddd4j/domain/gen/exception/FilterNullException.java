package com.ddd4j.domain.gen.exception;

import com.ddd4j.domain.DomainException;
import com.ddd4j.domain.util.ErrorCode;

public class FilterNullException extends DomainException {

    public FilterNullException() {
        super(ErrorCode.GEN_INFO_FILTER_NULL);
    }
}
