package com.ddd4j.domain.gen.exception;

import com.ddd4j.domain.DomainException;
import com.ddd4j.domain.util.ErrorCode;

public class FilterTypeNullException extends DomainException {

    public FilterTypeNullException() {
        super(ErrorCode.GEN_INFO_FILTER_TYPE_NULL);
    }
}
