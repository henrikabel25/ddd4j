package com.ddd4j.domain.permissionColumn.exception;

import com.ddd4j.domain.DomainException;
import com.ddd4j.domain.util.ErrorCode;

public class PermissionColumnSubjectDuplicateException extends DomainException {

    public PermissionColumnSubjectDuplicateException() {
        super(ErrorCode.PERMISSION_COLUMN_SUBJECT_DUPLICATE);
    }
}
