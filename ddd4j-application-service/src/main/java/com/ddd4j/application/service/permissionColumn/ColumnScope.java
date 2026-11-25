package com.ddd4j.application.service.permissionColumn;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/**
 * 一次请求的列权限作用域（黑名单口径，D2/D20）：<b>哪个数据类的哪些字段本次不许出现在响应里</b>。
 * <p>键是类全名，值是该类被屏蔽的字段名集合。生效点在序列化层（{@link ColumnScopeJacksonSupport}），
 * 判定只看值的<b>运行时类</b>，所以分页 items、旁路接口的裸 List、嵌套树子节点走的是同一份判定，
 * 不需要每个 QueryService 各调一次（旧 {@code ColumnResponseFilter} 的 22 处调用点因此作废）。
 * <p>{@code hiddenByClass} 为空 = 本次没有任何屏蔽 = 全部可见（fail-open 与"没配过规则"同一个值，
 * 不额外再分一层 {@code all} 位；对外的 {@code all} 由本对象 {@link #isEmpty()} 反推）。
 */
public final class ColumnScope {

    /**
     * 作用域放进 {@code ServerWebExchange.getAttributes()}（= 编码器 {@code getEncodeHints} 收到的
     * {@code ServerHttpRequest.getAttributes()}，实测同一份）的键。
     */
    public static final String REQUEST_ATTRIBUTE = "col:scope:req";

    /** 编码器 hints 里的键（{@link Jackson2JsonEncoder} 子类内部传递用）。 */
    public static final String HINT_KEY = "col:scope:hint";

    /** {@code ObjectWriter.withAttribute} 的键，序列化层从 {@code SerializerProvider.getAttribute} 读。 */
    public static final String JACKSON_ATTRIBUTE = "colScope";

    private static final ColumnScope NONE = new ColumnScope(Map.of());

    private final Map<String, Set<String>> hiddenByClass;

    private ColumnScope(Map<String, Set<String>> hiddenByClass) {
        this.hiddenByClass = hiddenByClass;
    }

    public static ColumnScope none() {
        return NONE;
    }

    /**
     * 只有"确实屏蔽了至少一个字段"的类才进来；空集合的类不建条目，使 {@link #isEmpty()} 能直接当快速路径用。
     */
    public static ColumnScope of(Map<String, Set<String>> hiddenByClass) {
        if (hiddenByClass == null || hiddenByClass.isEmpty()) {
            return NONE;
        }
        Map<String, Set<String>> copy = new LinkedHashMap<>();
        hiddenByClass.forEach((className, fields) -> {
            if (className != null && fields != null && !fields.isEmpty()) {
                copy.put(className, Collections.unmodifiableSet(new LinkedHashSet<>(fields)));
            }
        });
        return copy.isEmpty() ? NONE : new ColumnScope(Collections.unmodifiableMap(copy));
    }

    public boolean isEmpty() {
        return hiddenByClass.isEmpty();
    }

    /**
     * 屏蔽判定：类不在作用域里 = 一个字段都不屏蔽（D5 共享接口豁免、D9 清单缺失都是这条路径）。
     */
    public boolean isHidden(Class<?> type, String fieldName) {
        if (type == null || fieldName == null) {
            return false;
        }
        Set<String> hidden = hiddenByClass.get(type.getName());
        return hidden != null && hidden.contains(fieldName);
    }

    public Set<String> hiddenFields(String className) {
        return hiddenByClass.getOrDefault(className, Set.of());
    }

    /**
     * 本次作用域涉及的类（给前端下发 {@code visibleFields} 时定位"这一页是哪份数据"用）。
     */
    public Set<String> classNames() {
        return hiddenByClass.keySet();
    }
}
