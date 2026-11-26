package com.ddd4j.application.service.permissionColumn;

import com.ddd4j.domain.util.PageResponse;
import lombok.Data;

import java.util.ArrayList;
import java.util.List;

@Data
public class ColumnScopedPageResponse {

    private List<Object> items;

    private long total;

    private int pageNum;

    private int pageSize;

    public ColumnScopedPageResponse(List<?> items, long total, int pageNum, int pageSize) {
        this.items = items == null ? new ArrayList<>() : new ArrayList<>(items);
        this.total = total;
        this.pageNum = pageNum;
        this.pageSize = pageSize;
    }

    public static ColumnScopedPageResponse of(PageResponse<?> page) {
        return new ColumnScopedPageResponse(page.getItems(), page.getTotal(), page.getPageNum(), page.getPageSize());
    }
}
