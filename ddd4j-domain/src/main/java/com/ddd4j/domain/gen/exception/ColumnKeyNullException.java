package com.ddd4j.domain.gen.exception;

import com.ddd4j.domain.DomainException;
import com.ddd4j.domain.util.ErrorCode;

public class ColumnKeyNullException extends DomainException {

    public ColumnKeyNullException() {
        super(ErrorCode.GEN_INFO_COLUMN_KEY_NULL);
    }
}
