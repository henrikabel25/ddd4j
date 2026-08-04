package com.ddd4j.domain.gen.exception;

import com.ddd4j.domain.DomainException;
import com.ddd4j.domain.util.ErrorCode;

public class ColumnTypeNullException extends DomainException {

    public ColumnTypeNullException() {
        super(ErrorCode.GEN_INFO_COLUMN_TYPE_NULL);
    }
}
