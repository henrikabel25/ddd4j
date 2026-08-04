package com.ddd4j.domain.dept.exception;

import com.ddd4j.domain.DomainException;
import com.ddd4j.domain.util.ErrorCode;

public class DeptStatusNullException extends DomainException {

    public DeptStatusNullException() {
        super(ErrorCode.DEPT_STATUS_NULL);
    }
}