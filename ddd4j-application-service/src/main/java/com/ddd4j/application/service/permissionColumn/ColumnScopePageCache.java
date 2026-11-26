package com.ddd4j.application.service.permissionColumn;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.Data;

import java.util.Map;

@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class ColumnScopePageCache {

    private Map<String, String> apiGroupIndex;

    private Map<String, ColumnScopeResult> byGroup;

    public ColumnScopePageCache() {
    }

    public ColumnScopePageCache(Map<String, String> apiGroupIndex, Map<String, ColumnScopeResult> byGroup) {
        this.apiGroupIndex = apiGroupIndex;
        this.byGroup = byGroup;
    }
}
