package com.springddd.application.service.permissionRow;

import lombok.Data;

import java.util.Set;

/**
 * 行级范围解析结果：ALL（all=true，不加过滤）或可见用户名集合（可能为空 = fail-closed 空结果）。
 * 需要 Jackson 序列化（Redis 缓存），保留默认构造器。
 */
@Data
public class RowScopeResult {

    private boolean all;

    private Set<String> visibleUsernames;

    public static RowScopeResult all() {
        RowScopeResult result = new RowScopeResult();
        result.setAll(true);
        result.setVisibleUsernames(Set.of());
        return result;
    }

    public static RowScopeResult empty() {
        RowScopeResult result = new RowScopeResult();
        result.setAll(false);
        result.setVisibleUsernames(Set.of());
        return result;
    }

    public static RowScopeResult of(Set<String> visibleUsernames) {
        RowScopeResult result = new RowScopeResult();
        result.setAll(false);
        result.setVisibleUsernames(visibleUsernames);
        return result;
    }
}
