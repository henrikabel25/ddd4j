package com.ddd4j.spikes.columnscope;

import java.util.Map;
import java.util.Set;

/**
 * 打样用最小作用域模型：一份"某个类里哪些字段本次不能出现在响应里"的清单。
 * 正式实现里这份数据由 ColumnScopeResolver 按 (数据类, READ) 算出来，这里只是打样替身。
 */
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
