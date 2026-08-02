package com.ddd4j.domain.dict.exception;

import com.ddd4j.domain.DomainException;
import com.ddd4j.domain.util.ErrorCode;

public class DictDictStatusNullException extends DomainException {

    public DictDictStatusNullException() {
        super(ErrorCode.DICT_DICTSTATUS_NULL);
    }
}
