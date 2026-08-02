package com.ddd4j.domain.gen.exception;

import com.ddd4j.domain.DomainException;
import com.ddd4j.domain.util.ErrorCode;

public class DictIdNullException extends DomainException {

    public DictIdNullException() {
        super(ErrorCode.GEN_INFO_DICT_ID_NULL);
    }
}