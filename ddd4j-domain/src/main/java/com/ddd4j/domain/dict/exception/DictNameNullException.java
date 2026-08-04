package com.ddd4j.domain.dict.exception;

import com.ddd4j.domain.DomainException;
import com.ddd4j.domain.util.ErrorCode;

public class DictNameNullException extends DomainException {

    public DictNameNullException() {
        super(ErrorCode.DICT_NAME_NULL);
    }
}
