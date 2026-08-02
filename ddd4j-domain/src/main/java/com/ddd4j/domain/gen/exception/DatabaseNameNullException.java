package com.ddd4j.domain.gen.exception;

import com.ddd4j.domain.DomainException;
import com.ddd4j.domain.util.ErrorCode;

public class DatabaseNameNullException extends DomainException {

    public DatabaseNameNullException() {
        super(ErrorCode.GEN_INFO_DATABASE_NAME_NULL);
    }
}
