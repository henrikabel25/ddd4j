package com.ddd4j.domain.permissionColumn.exception;

import com.ddd4j.domain.DomainException;
import com.ddd4j.domain.util.ErrorCode;

public class PermissionColumnFieldRuleKeyNullException extends DomainException {

    public PermissionColumnFieldRuleKeyNullException() {
        super(ErrorCode.PERMISSION_COLUMN_FIELD_RULE_KEY_NULL);
    }
}
