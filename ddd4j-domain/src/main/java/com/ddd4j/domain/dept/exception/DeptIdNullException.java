package com.ddd4j.domain.dept.exception;

import com.ddd4j.domain.DomainException;
import com.ddd4j.domain.util.ErrorCode;

public class DeptIdNullException extends DomainException {

    public DeptIdNullException() {
        super(ErrorCode.DEPT_ID_NULL);
    }
}
