package com.ddd4j.domain.gen.exception;

import com.ddd4j.domain.DomainException;
import com.ddd4j.domain.util.ErrorCode;

public class OrderNullException extends DomainException {

    public OrderNullException() {
        super(ErrorCode.GEN_INFO_ORDER_NULL);
    }
}
