package com.ddd4j.domain.dept.exception;

import com.ddd4j.domain.DomainException;
import com.ddd4j.domain.util.ErrorCode;

public class SortOrderNullException extends DomainException {

    public SortOrderNullException() {
        super(ErrorCode.DEPT_SORT_ORDER_NULL);
    }
}