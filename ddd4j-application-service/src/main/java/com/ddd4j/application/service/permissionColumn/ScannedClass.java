package com.ddd4j.application.service.permissionColumn;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 扫描基线的一个条目：<b>一份数据类</b>（View 或 Command）在代码里到底长什么样。
 * <p>六个成员全部来自源码反射实测，没有任何按名字猜的判定：
 * {@code fieldNames} 取 {@code getDeclaredFields()} 去掉 {@code static}/{@code transient}/合成字段；
 * {@code requiredFields} = 字段上的 {@code @NotNull}/{@code @NotBlank}/{@code @NotEmpty}
 * ∪ 内置页面必填常量（{@link ColumnInventoryScanner#builtinRequired(String)}，D11 第二轨）；
 * {@code structFields} = 字段名 ∩ {@link ColumnInventoryScanner#STRUCT_FIELDS}（D6，永不屏蔽）；
 * {@code pagePaths} 来自 {@code com.ddd4j.web} 各 controller 的 {@code @RequestMapping} 前缀，
 * 扫不到就是空集（不编）。
 *
 * @param className      类全名，规则表 {@code target_class} 存的就是它
 * @param source         来源：读侧 View 还是写侧 Command
 * @param fieldNames     字段名，保持源码声明顺序（配置台按这个顺序列字段）
 * @param requiredFields 必填字段名（配置台据此置灰，D11）
 * @param structFields   结构字段名（{@code id}/{@code version}/{@code deleteStatus} 一类）
 * @param pagePaths      使用该类的页面路径前缀
 */
public record ScannedClass(String className, Source source, List<String> fieldNames,
                           Set<String> requiredFields, Set<String> structFields, Set<String> pagePaths) {

    public ScannedClass {
        fieldNames = fieldNames == null ? List.of() : List.copyOf(fieldNames);
        requiredFields = sorted(requiredFields);
        structFields = sorted(structFields);
        pagePaths = sorted(pagePaths);
    }

    /**
     * 字典序 + 不可变：清单要能逐页打印比对，顺序乱一次就没法 diff。
     */
    static Set<String> sorted(Set<String> names) {
        return names == null ? Set.of()
                : Collections.unmodifiableSet(new LinkedHashSet<>(names.stream().sorted().toList()));
    }

    public String simpleName() {
        int last = className.lastIndexOf('.');
        return last < 0 ? className : className.substring(last + 1);
    }

    public Set<String> fieldNamesAsSet() {
        return Set.copyOf(fieldNames);
    }

    public boolean hasField(String field) {
        return field != null && fieldNames.contains(field);
    }

    /**
     * 屏蔽这些字段没有任何意义（D6）：树展不开、乐观锁失效，所以配置台置灰、保存时拒绝。
     */
    public boolean isStruct(String field) {
        return structFields.contains(field);
    }

    /**
     * 同一份业务数据的读与写是两条规则（{@code action=READ} 与 {@code CREATE}/{@code UPDATE}），
     * 所以 View 与 Command 都要扫，只扫 View 会让写侧拿不到清单。
     */
    public enum Source {
        VIEW, COMMAND
    }
}
