package com.ddd4j.domain.dept.exception;

import com.ddd4j.domain.DomainException;
import com.ddd4j.domain.util.ErrorCode;

public class DeptNameNullException extends DomainException {

    public DeptNameNullException() {
        super(ErrorCode.DEPT_NAME_NULL);
    }
}
