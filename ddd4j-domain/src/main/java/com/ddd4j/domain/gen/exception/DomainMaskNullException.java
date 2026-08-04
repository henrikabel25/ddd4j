package com.ddd4j.domain.gen.exception;

import com.ddd4j.domain.DomainException;
import com.ddd4j.domain.util.ErrorCode;

public class DomainMaskNullException extends DomainException {

    public DomainMaskNullException() {
        super(ErrorCode.GEN_AGGREGATE_DOMAIN_MASK_NULL);
    }
}
