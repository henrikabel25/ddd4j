package com.ddd4j.application.service.permissionColumn;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.Data;

import java.util.Map;

/**
 * 列级范围解析的页面级缓存值（契约 C-4 / D14）：key = {@code col:scope:{userId}:{pageMenuId}}，TTL 30min，
 * 值结构由旧的"按按钮 api 定位"（{@code byApi}）改为"页面 × 实体组"两份数据：
 * <ul>
 *   <li>{@link #apiGroupIndex}：归一化 api → 实体组名（来自 {@link EntityGroupResolver#apiGroupIndex(Long)}）。
 *       运行期用它把本次请求定位到所属组；<b>不在 map 里的 api 就不属于本页</b>，
 *       据此自然形成 D5 的跨页共享接口豁免（下拉/树/选择器与权限控制台自举安全，V12/V13）。</li>
 *   <li>{@link #byGroup}：实体组名 → 该主体在该组的合并结果。键数量从"该页按钮数"（实测最多 17）
 *       降到"该页实体组数"（实测 1-4），一次页面解析、单键读写（D14）。</li>
 * </ul>
 *
 * <h3>旧值兼容（本次结构变更必须处理）</h3>
 * Redis 里可能残留上一代形态 {@code {"byApi":{...}}}。两种失败路径都必须安全降级为"缓存未命中"，不许把异常抛到请求链上：
 * <ol>
 *   <li>Jackson 对未知属性 {@code byApi} 报错——类上的
 *       {@link JsonIgnoreProperties#ignoreUnknown()} 直接掐掉这条路（与全局
 *       {@code FAIL_ON_UNKNOWN_PROPERTIES} 配置无关，注解优先级更高）；</li>
 *   <li>反序列化成功但 {@code apiGroupIndex}/{@code byGroup} 为 {@code null}——由
 *       {@code ColumnScopeResolver} 的形态检查识别为旧值，按未命中回源重算并覆盖，绝不直接取用（否则 NPE）。</li>
 * </ol>
 * 旧 {@code byApi} 字段已删除：新代码不读它，读到也没有语义（按钮坐标在 D1/D8 里已作废）。
 */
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
