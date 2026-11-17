package com.ddd4j.application.service.permissionColumn;

import lombok.extern.slf4j.Slf4j;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 列权限写路径字段反射工具：按命令 DTO 的 java 字段名操作命令对象（字段名与读路径剔除的 key 一致）。
 * strip（create）：白名单外字段忽略提交值——对象字段置 null，<b>基本类型字段用类型零值覆盖</b>（D19）；
 * backfill（update）：白名单外字段用旧领域对象同名字段值回填——基本类型字段同样回填（D19，
 * 装不了 null 的字段绝不允许落到 java 默认值把已有数据清掉），广度优先递归下钻聚合内嵌对象，
 * 命中 record 值对象（如 Username）时自动取 value() 组件；类型不兼容或找不到同名字段时保留命令原值。
 * 审计字段（createBy 等）不在命令 DTO 内，天然不受影响。
 *
 * <h2>D19 废除的旧口径</h2>
 * 旧实现在 strip/backfill 两处对 {@code field.getType().isPrimitive()} 直接 {@code continue}
 * ——即"基本类型字段读被剔、写不拦"（需求文档 E10 实测的语义漏洞）。现在语义统一为
 * <b>看不见就不能改、也不能带值进来</b>。
 * 注意：{@link #isSimple(Class)} 里的 {@code type.isPrimitive()} 是"要不要继续下钻对象图"的类型判定，
 * 与本节无关，保留原样。
 *
 * <h2>装箱兼容</h2>
 * 命令字段若是基本类型（{@code int.class}），{@code Class#isInstance} 对装箱旧值恒为 false，
 * 故 {@link #matchesType(Object, Class)} 额外按 {@link #wrap(Class) 装箱类型} 比对，并对旧值为其它
 * {@link Number} 的情况做一次窄化/宽化转换（{@code long} 字段收 {@code Integer} 旧值等）。
 */
@Slf4j
final class ColumnFieldIntrospector {

    private static final int MAX_DEPTH = 6;

    /** D19 create：基本类型字段装不了 null，白名单外一律用类型零值覆盖（0 / false / 0.0d / '\0'）。 */
    private static final Map<Class<?>, Object> PRIMITIVE_ZERO_VALUES = Map.ofEntries(
            Map.entry(boolean.class, Boolean.FALSE),
            Map.entry(byte.class, (byte) 0),
            Map.entry(short.class, (short) 0),
            Map.entry(int.class, 0),
            Map.entry(long.class, 0L),
            Map.entry(float.class, 0.0f),
            Map.entry(double.class, 0.0d),
            Map.entry(char.class, (char) 0));

    private static final Map<Class<?>, Class<?>> PRIMITIVE_WRAPPERS = Map.ofEntries(
            Map.entry(boolean.class, Boolean.class),
            Map.entry(byte.class, Byte.class),
            Map.entry(short.class, Short.class),
            Map.entry(int.class, Integer.class),
            Map.entry(long.class, Long.class),
            Map.entry(float.class, Float.class),
            Map.entry(double.class, Double.class),
            Map.entry(char.class, Character.class));

    private ColumnFieldIntrospector() {
    }

    /**
     * create：把命令中不在 visibleFields 的字段忽略提交值（D19）。
     * 对象字段置 null；基本类型字段无法置 null，用类型零值覆盖（0/false/0.0d/'\0'）。
     */
    static void strip(Object command, Set<String> visibleFields) {
        if (command == null) {
            return;
        }
        Set<String> visible = visibleFields == null ? Set.of() : visibleFields;
        for (Field field : allFields(command.getClass())) {
            if (!isBusinessField(field) || visible.contains(field.getName())) {
                continue;
            }
            boolean primitive = field.getType().isPrimitive();
            try {
                field.setAccessible(true);
                field.set(command, primitive ? PRIMITIVE_ZERO_VALUES.get(field.getType()) : null);
            } catch (ReflectiveOperationException | SecurityException | IllegalArgumentException ex) {
                log.warn("column strip failed, field {}#{}: {}", command.getClass().getSimpleName(), field.getName(), ex.getMessage());
            }
        }
    }

    /**
     * update：把命令中不在 visibleFields 的字段用 oldSource（旧领域对象）的同名字段值回填；
     * 基本类型字段同样回填（D19），旧值缺失/null 时按类型零值兜底并告警——
     * 绝不允许把看不见字段的<b>提交值</b>写进去，也不允许静默把已有数据清成 java 默认值。
     * 找不到同名字段或类型不兼容时保留命令原值（fail-open，与原口径一致）。
     */
    static void backfill(Object command, Object oldSource, Set<String> visibleFields) {
        if (command == null || oldSource == null) {
            return;
        }
        Set<String> visible = visibleFields == null ? Set.of() : visibleFields;
        for (Field field : allFields(command.getClass())) {
            if (!isBusinessField(field) || visible.contains(field.getName())) {
                continue;
            }
            Lookup lookup = findValue(oldSource, field.getName(), field.getType());
            if (lookup.found() && lookup.value() == null && field.getType().isPrimitive()) {
                // 旧值是 null 而命令字段装不了 null：与 create 同口径落类型零值，并显式告警（不静默）
                log.warn("column backfill got null old value for primitive field {}#{}, use zero value (D19)",
                        command.getClass().getSimpleName(), field.getName());
                lookup = Lookup.found(PRIMITIVE_ZERO_VALUES.get(field.getType()));
            }
            if (!lookup.found()) {
                continue;
            }
            try {
                field.setAccessible(true);
                field.set(command, lookup.value());
            } catch (ReflectiveOperationException | SecurityException | IllegalArgumentException ex) {
                log.warn("column backfill failed, field {}#{}: {}", command.getClass().getSimpleName(), field.getName(), ex.getMessage());
            }
        }
    }

    /**
     * V9 写侧判定：命令里是否存在<b>至少一个</b>名字落在给定白名单内的业务字段（即"这条命令还有可改的字段"）。
     * 调用方须传入<b>已剔除结构字段</b>的白名单（{@code ColumnScopeWriteGuard} 负责剔除）：
     * 白名单为空、只剩结构字段、或剩下的键在本命令 DTO 里根本没有同名字段（如只勾了审计列），
     * 本方法都返回 false —— 调用方据此拒绝整条命令，而不是"全部回填旧值后保存成功"那种静默放过。
     */
    static boolean hasWritableField(Object command, Set<String> writableFields) {
        if (command == null || writableFields == null || writableFields.isEmpty()) {
            return false;
        }
        for (Field field : allFields(command.getClass())) {
            if (isBusinessField(field) && writableFields.contains(field.getName())) {
                return true;
            }
        }
        return false;
    }

    /**
     * 在 source 对象图中按字段名查找旧值：逐层匹配字段名，未命中则下钻复杂字段（BFS，浅层优先）；
     * 命中值为 record 值对象时取 value() 组件并校验与目标类型兼容。
     */
    private static Lookup findValue(Object source, String name, Class<?> targetType) {
        Deque<Object[]> queue = new ArrayDeque<>();
        Set<Object> visited = java.util.Collections.newSetFromMap(new IdentityHashMap<>());
        queue.add(new Object[]{source, 0});
        visited.add(source);
        while (!queue.isEmpty()) {
            Object[] frame = queue.poll();
            Object current = frame[0];
            int depth = (Integer) frame[1];
            if (current == null || depth > MAX_DEPTH || isSimple(current.getClass())) {
                continue;
            }
            for (Field field : allFields(current.getClass())) {
                if (!isBusinessField(field)) {
                    continue;
                }
                Object value;
                try {
                    field.setAccessible(true);
                    value = field.get(current);
                } catch (ReflectiveOperationException | SecurityException ex) {
                    continue;
                }
                if (field.getName().equals(name)) {
                    return adapt(value, targetType);
                }
                if (value != null && !isSimple(value.getClass()) && visited.add(value)) {
                    queue.add(new Object[]{value, depth + 1});
                }
            }
        }
        return Lookup.notFound();
    }

    /**
     * 命中值的类型适配：直接兼容 / null 原样返回；record 值对象取 value() 组件；数值旧值允许宽窄转换
     * （基本类型目标字段装不了 {@code Long} 旧值以外的类型，装箱比对见 {@link #matchesType}）；
     * 其余视为未找到（保留命令原值）。
     */
    private static Lookup adapt(Object value, Class<?> targetType) {
        if (value == null || matchesType(value, targetType)) {
            return Lookup.found(value);
        }
        try {
            Method accessor = value.getClass().getMethod("value");
            Object inner = accessor.invoke(value);
            if (inner == null || matchesType(inner, targetType)) {
                return Lookup.found(inner);
            }
            Object numeric = coerceNumber(inner, targetType);
            return numeric != null ? Lookup.found(numeric) : Lookup.notFound();
        } catch (ReflectiveOperationException | SecurityException ignored) {
            // 无 value() 访问器或调用失败：仍允许数值转换，其余按未找到处理
            Object numeric = coerceNumber(value, targetType);
            return numeric != null ? Lookup.found(numeric) : Lookup.notFound();
        }
    }

    /**
     * 类型兼容判定：对象字段用 {@code isInstance}；基本类型字段（{@code int.class}）对装箱旧值恒不满足
     * {@code isInstance}，改按装箱类型比对（D19 回填必需）。
     */
    private static boolean matchesType(Object value, Class<?> targetType) {
        return targetType.isInstance(value) || wrap(targetType).isInstance(value);
    }

    /** 基本类型 → 装箱类型；对象类型原样返回。 */
    private static Class<?> wrap(Class<?> type) {
        Class<?> wrapper = PRIMITIVE_WRAPPERS.get(type);
        return wrapper != null ? wrapper : type;
    }

    /**
     * 数值宽窄转换：仅当目标字段是数值类型且旧值是 {@link Number} 时转换（如 {@code int} 字段收 {@code Long} 旧值）。
     * 不适用返回 null。
     */
    private static Object coerceNumber(Object value, Class<?> targetType) {
        if (!(value instanceof Number number)) {
            return null;
        }
        Class<?> wrapper = wrap(targetType);
        if (wrapper == Integer.class) {
            return number.intValue();
        }
        if (wrapper == Long.class) {
            return number.longValue();
        }
        if (wrapper == Short.class) {
            return number.shortValue();
        }
        if (wrapper == Byte.class) {
            return number.byteValue();
        }
        if (wrapper == Double.class) {
            return number.doubleValue();
        }
        if (wrapper == Float.class) {
            return number.floatValue();
        }
        return null;
    }

    private static boolean isBusinessField(Field field) {
        return !Modifier.isStatic(field.getModifiers()) && !field.isSynthetic();
    }

    private static List<Field> allFields(Class<?> type) {
        List<Field> fields = new ArrayList<>();
        for (Class<?> current = type; current != null && current != Object.class; current = current.getSuperclass()) {
            fields.addAll(List.of(current.getDeclaredFields()));
        }
        return fields;
    }

    private static boolean isSimple(Class<?> type) {
        return type.isPrimitive() || type.isEnum()
                || CharSequence.class.isAssignableFrom(type)
                || Number.class.isAssignableFrom(type)
                || Boolean.class == type || Character.class == type
                || java.time.temporal.Temporal.class.isAssignableFrom(type)
                || java.util.Date.class.isAssignableFrom(type)
                || java.util.UUID.class.isAssignableFrom(type)
                || Class.class.isAssignableFrom(type);
    }

    private record Lookup(boolean found, Object value) {
        static Lookup found(Object value) {
            return new Lookup(true, value);
        }

        static Lookup notFound() {
            return new Lookup(false, null);
        }
    }
}
