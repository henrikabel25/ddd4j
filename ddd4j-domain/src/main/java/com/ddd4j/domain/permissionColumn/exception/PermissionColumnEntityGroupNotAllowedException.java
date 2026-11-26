package com.ddd4j.domain.permissionColumn.exception;

import com.ddd4j.domain.DomainException;
import com.ddd4j.domain.util.ErrorCode;

import java.util.Collection;
import java.util.stream.Collectors;

public class PermissionColumnEntityGroupNotAllowedException extends DomainException {

    public PermissionColumnEntityGroupNotAllowedException(String entityGroup, Collection<String> allowedGroups) {
        super(ErrorCode.PERMISSION_COLUMN_ENTITY_GROUP_NOT_ALLOWED, entityGroup, join(allowedGroups));
    }

    private static String join(Collection<String> allowedGroups) {
        if (allowedGroups == null || allowedGroups.isEmpty()) {
            return "（该页当前无实体组）";
        }
        return allowedGroups.stream().sorted().collect(Collectors.joining(", ", "[", "]"));
    }
}
