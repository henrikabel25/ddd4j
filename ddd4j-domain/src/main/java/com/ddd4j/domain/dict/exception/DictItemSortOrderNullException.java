package com.ddd4j.domain.dict.exception;

import com.ddd4j.domain.DomainException;
import com.ddd4j.domain.util.ErrorCode;

public class DictItemSortOrderNullException extends DomainException {

    public DictItemSortOrderNullException() {
        super(ErrorCode.DICT_ITEM_SORTORDER_NULL);
    }
}
