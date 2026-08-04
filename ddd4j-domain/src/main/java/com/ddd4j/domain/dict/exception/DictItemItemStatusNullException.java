package com.ddd4j.domain.dict.exception;

import com.ddd4j.domain.DomainException;
import com.ddd4j.domain.util.ErrorCode;

public class DictItemItemStatusNullException extends DomainException {

    public DictItemItemStatusNullException() {
        super(ErrorCode.DICT_ITEM_ITEMSTATUS_NULL);
    }
}
