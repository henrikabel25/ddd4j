package com.ddd4j.application.service.permissionColumn;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ddd4j.domain.util.PageResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 读路径剔列（核心子域 9；各业务 QueryService 的分页接入点共用，勿复制粘贴）。
 *
 * <h2>公开签名冻结</h2>
 * {@link #filterPage(Long, String, PageResponse)} 被 22 处调用（12 个 QueryService 的 index + recycle 路径）。
 * E8 是本需求的反证：坐标收敛<b>不得</b>扩散到业务代码，故本方法签名与 {@link ColumnScopedPageResponse}
 * 的对外字段（{@code all}/{@code visibleFields}/{@code fieldLabels}）一律不变（契约 C-4，前端 Agent 10 依赖）。
 *
 * <h2>坐标口径（页面 × 实体组，D1/D4/D18）</h2>
 * 本类<b>只做过滤，不做定位</b>：定位（api 属于本页哪个实体组、非法 menuId 的 D7 反查、ADMIN 豁免、
 * 无规则 fail-open）全部在 {@link ColumnScopeResolver} 一处完成，本类只消费它的 {@code all} 位。
 *
 * <ul>
 *   <li><b>D5 生效面</b>：解析器对"api ∉ 本页 {@code apiGroupIndex} 键集合"（跨页共享接口，如
 *       {@code /sys/dept/tree}、{@code /sys/role/all}）与"api 根本未登记"一律返回 {@code all=true}，
 *       本类据此原样返回。共享接口豁免因此<b>只有解析阶段一处判定</b>——本类若再按 api 自行匹配一次
 *       就成了第二个放行口（两侧叠加二次放行，规则形同虚设），故这里刻意<b>不</b>复制 api 匹配逻辑
 *       （规范化也只有 {@link EntityGroupResolver#normalizeApi(String)} 一份实现）。</li>
 *   <li><b>D6 结构字段硬豁免</b>：{@link FieldLockMetadata#STRUCT_FIELDS}
 *       （{@code id/parentId/children/hasChildren/version/deleteStatus}）无论白名单是否包含都必须保留。
 *       豁免落在<b>过滤阶段</b>（本类），解析阶段（{@link ColumnScopeResolver#merge}）仍输出纯白名单——
 *       如此解析结果只有一份语义（写侧 {@code ColumnScopeWriteGuard} 直接取用），读侧的保留判断也只有一处，
 *       不会出现"解析已放宽 + 过滤再放宽"的两层放行。清单取常量，禁止在本类抄第二份字面量。</li>
 *   <li><b>V9 空并集 ≠ ALL</b>：{@code all=false} 且白名单为空 = 一个字段都不给（除 D6 结构字段外），
 *       与 {@code all=true}（全部可见）严格以 {@code all} 位区分，绝不把"空"当"全部"。</li>
 *   <li><b>性能</b>：{@code all=true} 走短路——不转 Map、不逐字段判断，items 原样是原 DTO，响应内容与旧行为一致。</li>
 *   <li><b>D9 fail-open</b>：解析结果为 null、{@code all=false} 却没有白名单（缓存值畸形）、
 *       或单行转换抛异常 → 该次响应按全部可见返回并 WARN，绝不让剔列把业务接口打成 500（V4"不报错、不白屏"）。</li>
 * </ul>
 *
 * <p>粒度为顶层字段（与既有行为、契约一致）：不递归嵌套对象；树接口的 {@code children} 由本节点整体保留。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ColumnResponseFilter {

    private static final TypeReference<LinkedHashMap<String, Object>> STRING_OBJECT_MAP = new TypeReference<>() {
    };

    private final ColumnScopeResolver columnScopeResolver;

    private final ObjectMapper objectMapper;

    /**
     * 分页响应字段剔除 + 可见列下发。
     *
     * @param menuId  页面菜单 id（服务端按请求路径反查得出，见 MenuIdRequestFilter）；为 null 时由 resolver 走 D7 反查，反查不到才 fail-open ALL
     * @param apiPath 当前端点路径（如 /sys/user/index）；本类只透传给 resolver 定位实体组，不做任何自己的匹配
     * @param page    已组装好的分页响应
     */
    public <T> Mono<ColumnScopedPageResponse> filterPage(Long menuId, String apiPath, PageResponse<T> page) {
        return columnScopeResolver.resolve(menuId, apiPath)
                .map(scope -> apply(scope, page, apiPath))
                .defaultIfEmpty(passThrough(page));
    }

    private <T> ColumnScopedPageResponse apply(ColumnScopeResult scope, PageResponse<T> page, String apiPath) {
        if (scope == null || scope.isAll()) {
            // D5 豁免（api 不属于本页）/ D9 fail-open（页面无规则、不命中、ADMIN）/ 解析异常兜底：原样返回，短路不逐字段判断
            return passThrough(page);
        }
        Set<String> whitelist = scope.getVisibleFields();
        if (whitelist == null) {
            log.warn("列范围解析结果 all=false 但 visibleFields 为 null（缓存值畸形），本次按全部可见 fail-open：api={}",
                    apiPath);
            return passThrough(page);
        }
        try {
            return strip(scope, whitelist, page);
        } catch (RuntimeException ex) {
            // 剔列自身出错不许打挂业务响应（V4）；解析链路的异常已在 resolver 内收口为 ALL
            log.warn("列字段剔除失败，本次按全部可见返回（fail-open，D9）：api={}, cause={}", apiPath, ex.toString());
            return passThrough(page);
        }
    }

    /**
     * all=true：items 原对象、{@code visibleFields}/{@code fieldLabels} 保持空集语义（与改造前逐字节一致）。
     */
    private <T> ColumnScopedPageResponse passThrough(PageResponse<T> page) {
        return new ColumnScopedPageResponse(page.getItems(), page.getTotal(), page.getPageNum(), page.getPageSize(),
                true, Set.of(), Map.of());
    }

    /**
     * 白名单剔列：顶层 key 不在白名单且不是 D6 结构字段 → 剔除。
     * 下发的 {@code visibleFields} = 白名单 ∪ <b>本次响应里实际保留下来的</b>结构字段（保持"items 的 key ⊆ visibleFields"，
     * 且不会凭空声明数据里不存在的字段）；{@code fieldLabels} 仍只来自命中规则（结构字段无规则 label，前端沿用原列标题）。
     */
    private <T> ColumnScopedPageResponse strip(ColumnScopeResult scope, Set<String> whitelist, PageResponse<T> page) {
        List<?> source = page.getItems() == null ? List.of() : page.getItems();
        List<Object> items = new ArrayList<>(source.size());
        Set<String> retainedStructFields = new LinkedHashSet<>();
        for (Object item : source) {
            items.add(toVisibleMap(item, whitelist, retainedStructFields));
        }
        Set<String> visibleFields = new LinkedHashSet<>(whitelist);
        visibleFields.addAll(retainedStructFields);
        Map<String, String> fieldLabels = scope.getFieldLabels() == null ? Map.of() : scope.getFieldLabels();
        return new ColumnScopedPageResponse(items, page.getTotal(), page.getPageNum(), page.getPageSize(),
                false, visibleFields, fieldLabels);
    }

    private Map<String, Object> toVisibleMap(Object item, Set<String> whitelist, Set<String> retainedStructFields) {
        if (item == null) {
            return Map.of();
        }
        Map<String, Object> map = objectMapper.convertValue(item, STRING_OBJECT_MAP);
        Map<String, Object> visible = new LinkedHashMap<>(map.size());
        map.forEach((key, value) -> {
            if (whitelist.contains(key)) {
                visible.put(key, value);
                return;
            }
            // D6：结构字段无论白名单是否包含都保留（清单单一来源 = FieldLockMetadata.STRUCT_FIELDS）
            if (FieldLockMetadata.STRUCT_FIELDS.contains(key)) {
                visible.put(key, value);
                retainedStructFields.add(key);
            }
        });
        return visible;
    }
}
