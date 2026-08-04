package com.ddd4j.domain.dict.exception;

import com.ddd4j.domain.DomainException;
import com.ddd4j.domain.util.ErrorCode;

public class DictItemValueNullException extends DomainException {

    public DictItemValueNullException() {
        super(ErrorCode.DICT_ITEM_VALUE_NULL);
    }
}
