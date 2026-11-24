package com.ddd4j.domain.permissionColumn;

import com.ddd4j.domain.permissionColumn.exception.PermissionColumnExcludedFieldUnknownException;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 一份数据类上的<b>屏蔽字段清单</b>（v2 D3 黑名单语义）。
 * <p>语义与老白名单正好相反，注释与判据都要按新口径读：
 * <ul>
 *   <li>清单里出现过的字段 = 不能看；</li>
 *   <li><b>空清单 = 一个都不屏蔽（全可见）</b>，不是老白名单那套"空数组 = 无任何可见字段"；</li>
 *   <li>这条规则上从没配过的字段，同样全可见。</li>
 * </ul>
 * 字段名按精确相等匹配，不做前缀与大小写放宽（{@code phone} 挡不住 {@code mobilePhone}）。
 * 空白元素一并拒绝：它既不会命中任何字段，又会让"这组到底屏蔽了什么"无法解释。
 */
public record ExcludedColumnFields(String targetClass, List<String> fields) {

    public ExcludedColumnFields {
        if (targetClass == null || targetClass.isBlank()) {
            throw new PermissionColumnExcludedFieldUnknownException(null, targetClass);
        }
        targetClass = targetClass.trim();
        fields = normalize(fields, targetClass);
    }

    /**
     * 校验清单里的字段确实属于该数据类（1974）。
     *
     * @param knownFields 该类扫描出来的字段名集合（内存里的扫描产物，不查库）
     */
    public ExcludedColumnFields requireBelongTo(Set<String> knownFields) {
        Set<String> known = knownFields == null ? Set.of() : knownFields;
        for (String field : fields) {
            if (!known.contains(field)) {
                throw new PermissionColumnExcludedFieldUnknownException(field, targetClass);
            }
        }
        return this;
    }

    public boolean hides(String fieldName) {
        return fields.contains(fieldName);
    }

    public boolean hidesNothing() {
        return fields.isEmpty();
    }

    private static List<String> normalize(List<String> raw, String targetClass) {
        if (raw == null || raw.isEmpty()) {
            return List.of();
        }
        Set<String> distinct = new LinkedHashSet<>();
        for (String field : raw) {
            if (field == null || field.isBlank()) {
                throw new PermissionColumnExcludedFieldUnknownException(field, targetClass);
            }
            distinct.add(field.trim());
        }
        return List.copyOf(distinct);
    }
}
