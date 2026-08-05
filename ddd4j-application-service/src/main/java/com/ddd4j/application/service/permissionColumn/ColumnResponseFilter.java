package com.ddd4j.application.service.permissionColumn;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.ddd4j.domain.util.PageResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;

import java.util.List;
import java.util.Map;

/**
 * 读路径列级字段剔除工具（各业务 QueryService 分页接入点共用，勿复制粘贴）：
 * 响应组装后调 {@link ColumnScopeResolver#resolve(Long, String)}；
 * all=true 原样返回（附 all=true 信号，前端不过滤列）；
 * all=false 把每条记录转 Map 后按 visibleFields 白名单剔除顶层 key（空白名单 = 空对象，V9）。
 * 嵌套结构不递归（顶层字段粒度）。
 */
@Component
@RequiredArgsConstructor
public class ColumnResponseFilter {

    private final ColumnScopeResolver columnScopeResolver;

    private final ObjectMapper objectMapper;

    /**
     * 分页响应字段剔除 + 可见列下发。
     *
     * @param menuId  X-Menu-Id 请求头（页面菜单 id）；为 null 时 resolver fail-open ALL
     * @param apiPath 当前端点路径（如 /sys/user/index），resolver 内部按页面子按钮匹配并做 create 兜底
     * @param page    已组装好的分页响应
     */
    public <T> Mono<ColumnScopedPageResponse> filterPage(Long menuId, String apiPath, PageResponse<T> page) {
        return columnScopeResolver.resolve(menuId, apiPath)
                .map(scope -> apply(scope, page));
    }

    private <T> ColumnScopedPageResponse apply(ColumnScopeResult scope, PageResponse<T> page) {
        List<?> items = scope.isAll()
                ? page.getItems()
                : page.getItems().stream().map(item -> toVisibleMap(scope, item)).toList();
        return new ColumnScopedPageResponse(items, page.getTotal(), page.getPageNum(), page.getPageSize(),
                scope.isAll(), scope.getVisibleFields(), scope.getFieldLabels());
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> toVisibleMap(ColumnScopeResult scope, Object item) {
        Map<String, Object> map = objectMapper.convertValue(item, Map.class);
        map.keySet().retainAll(scope.getVisibleFields());
        return map;
    }
}
