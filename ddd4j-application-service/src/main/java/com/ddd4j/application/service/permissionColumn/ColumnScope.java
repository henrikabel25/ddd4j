package com.ddd4j.application.service.permissionColumn;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

public final class ColumnScope {

    public static final String REQUEST_ATTRIBUTE = "col:scope:req";

    public static final String HINT_KEY = "col:scope:hint";

    public static final String JACKSON_ATTRIBUTE = "colScope";

    private static final ColumnScope NONE = new ColumnScope(Map.of());

    private final Map<String, Set<String>> hiddenByClass;

    private ColumnScope(Map<String, Set<String>> hiddenByClass) {
        this.hiddenByClass = hiddenByClass;
    }

    public static ColumnScope none() {
        return NONE;
    }

    public static ColumnScope of(Map<String, Set<String>> hiddenByClass) {
        if (hiddenByClass == null || hiddenByClass.isEmpty()) {
            return NONE;
        }
        Map<String, Set<String>> copy = new LinkedHashMap<>();
        hiddenByClass.forEach((className, fields) -> {
            if (className != null && fields != null && !fields.isEmpty()) {
                copy.put(className, Collections.unmodifiableSet(new LinkedHashSet<>(fields)));
            }
        });
        return copy.isEmpty() ? NONE : new ColumnScope(Collections.unmodifiableMap(copy));
    }

    public boolean isEmpty() {
        return hiddenByClass.isEmpty();
    }

    public boolean isHidden(Class<?> type, String fieldName) {
        if (type == null || fieldName == null) {
            return false;
        }
        Set<String> hidden = hiddenByClass.get(type.getName());
        return hidden != null && hidden.contains(fieldName);
    }

    public Set<String> hiddenFields(String className) {
        return hiddenByClass.getOrDefault(className, Set.of());
    }

    public Set<String> classNames() {
        return hiddenByClass.keySet();
    }
}
