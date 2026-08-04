package com.ddd4j.domain.permissionColumn.exception;

import com.ddd4j.domain.DomainException;
import com.ddd4j.domain.util.ErrorCode;

public class PermissionColumnSubjectRequiredException extends DomainException {

    public PermissionColumnSubjectRequiredException() {
        super(ErrorCode.PERMISSION_COLUMN_SUBJECT_REQUIRED);
    }
}
