package com.ddd4j.domain.dict.exception;

import com.ddd4j.domain.DomainException;
import com.ddd4j.domain.util.ErrorCode;

public class DictIdNullException extends DomainException {

    public DictIdNullException() {
        super(ErrorCode.DICT_ID_NULL);
    }
}
