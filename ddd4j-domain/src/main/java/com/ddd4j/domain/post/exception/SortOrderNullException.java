package com.ddd4j.domain.post.exception;

import com.ddd4j.domain.DomainException;
import com.ddd4j.domain.util.ErrorCode;

public class SortOrderNullException extends DomainException {

    public SortOrderNullException() {
        super(ErrorCode.POST_SORT_ORDER_NULL);
    }
}
