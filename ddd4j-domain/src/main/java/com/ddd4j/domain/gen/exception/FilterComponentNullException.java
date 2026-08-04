package com.ddd4j.domain.gen.exception;

import com.ddd4j.domain.DomainException;
import com.ddd4j.domain.util.ErrorCode;

public class FilterComponentNullException extends DomainException {

    public FilterComponentNullException() {
        super(ErrorCode.GEN_INFO_FILTER_COMPONENT_NULL);
    }
}
