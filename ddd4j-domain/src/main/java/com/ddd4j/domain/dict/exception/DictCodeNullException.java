package com.ddd4j.domain.dict.exception;

import com.ddd4j.domain.DomainException;
import com.ddd4j.domain.util.ErrorCode;

public class DictCodeNullException extends DomainException {

    public DictCodeNullException() {
        super(ErrorCode.DICT_CODE_NULL);
    }
}
