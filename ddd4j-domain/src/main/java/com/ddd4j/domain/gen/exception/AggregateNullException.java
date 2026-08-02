package com.ddd4j.domain.gen.exception;

import com.ddd4j.domain.DomainException;
import com.ddd4j.domain.util.ErrorCode;

public class AggregateNullException extends DomainException {

    public AggregateNullException() {
        super(ErrorCode.GEN_INFO_AGGREGATE_NULL);
    }
}
