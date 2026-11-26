package com.ddd4j.application.service.permissionColumn;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

public record ScannedClass(String className, Source source, List<String> fieldNames,
                           Set<String> requiredFields, Set<String> structFields, Set<String> pagePaths) {

    public ScannedClass {
        fieldNames = fieldNames == null ? List.of() : List.copyOf(fieldNames);
        requiredFields = sorted(requiredFields);
        structFields = sorted(structFields);
        pagePaths = sorted(pagePaths);
    }

    static Set<String> sorted(Set<String> names) {
        return names == null ? Set.of()
                : Collections.unmodifiableSet(new LinkedHashSet<>(names.stream().sorted().toList()));
    }

    public String simpleName() {
        int last = className.lastIndexOf('.');
        return last < 0 ? className : className.substring(last + 1);
    }

    public Set<String> fieldNamesAsSet() {
        return Set.copyOf(fieldNames);
    }

    public boolean hasField(String field) {
        return field != null && fieldNames.contains(field);
    }

    public boolean isStruct(String field) {
        return structFields.contains(field);
    }

    public enum Source {
        VIEW, COMMAND
    }
}
