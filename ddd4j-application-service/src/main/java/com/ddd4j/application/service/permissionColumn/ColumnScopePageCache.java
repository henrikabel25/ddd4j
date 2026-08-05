package com.ddd4j.application.service.permissionColumn;

import lombok.Data;

import java.util.Map;

/**
 * 列级范围解析的页面级缓存值：key = col:scope:{userId}:{pageMenuId}，
 * byApi 以按钮 api 路径（已规范化，不含 HTTP 方法前缀）为键存放该页面全部已配 api 按钮的解析结果。
 * 缓存中查不到 api = 该请求匹配不到按钮 = ALL（fail-open，V16）。
 */
@Data
public class ColumnScopePageCache {

    private Map<String, ColumnScopeResult> byApi;

    public ColumnScopePageCache() {
    }

    public ColumnScopePageCache(Map<String, ColumnScopeResult> byApi) {
        this.byApi = byApi;
    }
}
