package com.ddd4j.domain.gen.exception;

import com.ddd4j.domain.DomainException;
import com.ddd4j.domain.util.ErrorCode;

public class ColumnNameNullException extends DomainException {

    public ColumnNameNullException() {
        super(ErrorCode.GEN_INFO_COLUMN_NAME_NULL);
    }
}
