package com.ddd4j.application.service.permissionColumn;

import com.ddd4j.domain.util.PageResponse;
import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * 分页响应在列权限下的对外形态（F3 / 序号 6）。
 * <p>类本身<b>只装分页四件套</b>：{@code all}/{@code visibleFields} 不再由业务代码算好塞进来，
 * 而是在序列化时按本次请求的 {@link ColumnScope} 现算（{@link ColumnScopeJacksonSupport}），
 * 字段剔除也在那一层完成——所以 QueryService 侧不需要知道列权限存在。
 * <p>不继承 {@link PageResponse}：{@code ApiResponse.ok/validated} 会对 PageResponse 重新拆装，扩展字段会丢失。
 * <p>{@code fieldLabels} 已摘除（前端 {@code column-scope.ts} 取值处写死 {@code ?? {}}，缺键不炸）。
 */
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

    /**
     * 业务 QueryService 的唯一入口：原样包一层，不做任何字段判断。
     */
    public static ColumnScopedPageResponse of(PageResponse<?> page) {
        return new ColumnScopedPageResponse(page.getItems(), page.getTotal(), page.getPageNum(), page.getPageSize());
    }
}
