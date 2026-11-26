package com.ddd4j.domain.permissionColumn;

import com.ddd4j.domain.permissionColumn.exception.PermissionColumnExcludedFieldUnknownException;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

public record ExcludedColumnFields(String targetClass, List<String> fields) {

    public ExcludedColumnFields {
        if (targetClass == null || targetClass.isBlank()) {
            throw new PermissionColumnExcludedFieldUnknownException(null, targetClass);
        }
        targetClass = targetClass.trim();
        fields = normalize(fields, targetClass);
    }

    public ExcludedColumnFields requireBelongTo(Set<String> knownFields) {
        Set<String> known = knownFields == null ? Set.of() : knownFields;
        for (String field : fields) {
            if (!known.contains(field)) {
                throw new PermissionColumnExcludedFieldUnknownException(field, targetClass);
            }
        }
        return this;
    }

    public boolean hides(String fieldName) {
        return fields.contains(fieldName);
    }

    public boolean hidesNothing() {
        return fields.isEmpty();
    }

    private static List<String> normalize(List<String> raw, String targetClass) {
        if (raw == null || raw.isEmpty()) {
            return List.of();
        }
        Set<String> distinct = new LinkedHashSet<>();
        for (String field : raw) {
            if (field == null || field.isBlank()) {
                throw new PermissionColumnExcludedFieldUnknownException(field, targetClass);
            }
            distinct.add(field.trim());
        }
        return List.copyOf(distinct);
    }
}
