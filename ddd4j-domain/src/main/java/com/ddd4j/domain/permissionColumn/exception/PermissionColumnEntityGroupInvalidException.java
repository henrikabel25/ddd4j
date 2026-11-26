package com.ddd4j.domain.permissionColumn.exception;

import com.ddd4j.domain.DomainException;
import com.ddd4j.domain.util.ErrorCode;

public class PermissionColumnEntityGroupInvalidException extends DomainException {

    public PermissionColumnEntityGroupInvalidException(String entityGroup) {
        super(ErrorCode.PERMISSION_COLUMN_ENTITY_GROUP_INVALID, entityGroup);
    }
}
