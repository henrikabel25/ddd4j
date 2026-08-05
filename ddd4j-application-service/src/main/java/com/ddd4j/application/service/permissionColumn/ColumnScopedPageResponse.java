package com.ddd4j.application.service.permissionColumn;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 带列级可见字段下发的分页响应（在 PageResponse 协议 {items,total,pageNum,pageSize} 上扩展三个字段）：
 * all=true = 全部可见（前端不过滤列，items 原样）；all=false = items 已按 visibleFields 剔除顶层字段，
 * visibleFields/fieldLabels 下发给前端隐藏无权限列与设置列标题（D7）。
 * 不继承 PageResponse：ApiResponse.ok/validated 会对 PageResponse 重新拆装，扩展字段会丢失。
 */
@Data
public class ColumnScopedPageResponse {

    private List<Object> items;

    private long total;

    private int pageNum;

    private int pageSize;

    /**
     * true = 全部可见（fail-open 或无命中规则），前端据此不过滤列；false = 白名单生效。
     */
    private boolean all;

    /**
     * 可见字段白名单；all=false 且为空集 = 无任何可见字段（V9，items 均为空对象）。
     */
    private Set<String> visibleFields;

    /**
     * 白名单字段展示名（key → label，取自命中规则 fieldRules）。
     */
    private Map<String, String> fieldLabels;

    public ColumnScopedPageResponse(List<?> items, long total, int pageNum, int pageSize,
                                    boolean all, Set<String> visibleFields, Map<String, String> fieldLabels) {
        this.items = items == null ? new ArrayList<>() : new ArrayList<>(items);
        this.total = total;
        this.pageNum = pageNum;
        this.pageSize = pageSize;
        this.all = all;
        this.visibleFields = visibleFields;
        this.fieldLabels = fieldLabels;
    }
}
