package com.ddd4j.application.service.permissionColumn;

import lombok.Data;

import java.util.Map;
import java.util.Set;

/**
 * 列级范围解析结果：ALL（all=true，不剔除任何字段）或可见字段白名单（visibleFields 可能为空 = 无任何可见字段）。
 * fieldLabels 为白名单字段的展示名（供前端列标题用，取自命中规则的 fieldRules）。
 * 需要 Jackson 序列化（Redis 缓存），保留默认构造器。
 */
@Data
public class ColumnScopeResult {

    private boolean all;

    private Set<String> visibleFields;

    private Map<String, String> fieldLabels;

    public static ColumnScopeResult all() {
        ColumnScopeResult result = new ColumnScopeResult();
        result.setAll(true);
        result.setVisibleFields(Set.of());
        result.setFieldLabels(Map.of());
        return result;
    }

    public static ColumnScopeResult of(Set<String> visibleFields, Map<String, String> fieldLabels) {
        ColumnScopeResult result = new ColumnScopeResult();
        result.setAll(false);
        result.setVisibleFields(visibleFields);
        result.setFieldLabels(fieldLabels);
        return result;
    }
}
