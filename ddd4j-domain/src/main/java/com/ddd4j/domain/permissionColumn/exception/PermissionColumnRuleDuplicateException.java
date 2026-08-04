package com.ddd4j.domain.permissionColumn.exception;

import com.ddd4j.domain.DomainException;
import com.ddd4j.domain.util.ErrorCode;

public class PermissionColumnRuleDuplicateException extends DomainException {

    public PermissionColumnRuleDuplicateException() {
        super(ErrorCode.PERMISSION_COLUMN_RULE_DUPLICATE);
    }
}
