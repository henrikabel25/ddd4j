package com.ddd4j.domain.gen.exception;

import com.ddd4j.domain.DomainException;
import com.ddd4j.domain.util.ErrorCode;

public class ProjectNameNullException extends DomainException {

    public ProjectNameNullException() {
        super(ErrorCode.GEN_INFO_PROJECT_NAME_NULL);
    }
}
