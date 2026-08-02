package com.ddd4j.domain.dict.exception;

import com.ddd4j.domain.DomainException;
import com.ddd4j.domain.util.ErrorCode;

public class DictSortOrderNullException extends DomainException {

    public DictSortOrderNullException() {
        super(ErrorCode.DICT_SORTORDER_NULL);
    }
}
