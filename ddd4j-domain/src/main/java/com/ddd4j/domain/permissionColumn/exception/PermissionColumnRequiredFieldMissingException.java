package com.ddd4j.domain.permissionColumn.exception;

import com.ddd4j.domain.DomainException;
import com.ddd4j.domain.util.ErrorCode;

import java.util.Collection;
import java.util.stream.Collectors;

public class PermissionColumnRequiredFieldMissingException extends DomainException {

    public PermissionColumnRequiredFieldMissingException(String entityGroup, Collection<String> missingFields) {
        super(ErrorCode.PERMISSION_COLUMN_REQUIRED_FIELD_MISSING, entityGroup, join(missingFields));
    }

    private static String join(Collection<String> missingFields) {
        if (missingFields == null || missingFields.isEmpty()) {
            return "[]";
        }
        return missingFields.stream().sorted().collect(Collectors.joining(", ", "[", "]"));
    }
}
