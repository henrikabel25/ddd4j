package com.ddd4j.spikes.columnscope;

import java.util.Map;
import java.util.Set;

public record ColumnScopeSpike(Map<String, Set<String>> hiddenFieldsByClassName) {

    public static final String CONTEXT_KEY = "col:scope:spike";
    public static final String HINT_KEY = "col:scope:spike";
    public static final String ATTRIBUTE_KEY = "colScope";

    public boolean isHidden(Class<?> type, String fieldName) {
        return hiddenFieldsByClassName.getOrDefault(type.getName(), Set.of()).contains(fieldName);
    }

    public boolean isEmpty() {
        return hiddenFieldsByClassName.isEmpty();
    }
}
