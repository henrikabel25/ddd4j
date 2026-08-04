package com.ddd4j.domain.gen.exception;

import com.ddd4j.domain.DomainException;
import com.ddd4j.domain.util.ErrorCode;

public class TableNameNullException extends DomainException {

    public TableNameNullException() {
        super(ErrorCode.GEN_INFO_TABLE_NAME_NULL);
    }
}
