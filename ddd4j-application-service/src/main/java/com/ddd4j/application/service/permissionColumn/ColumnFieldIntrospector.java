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
 * 列权限写路径字段反射工具（F5 黑名单版）：按命令 DTO 的 java 字段名读写命令对象，
 * 字段名与读侧屏蔽的 key 同源（{@code field_rules} 的键）。
 * <ul>
 *   <li>{@link #stripHidden}：create 忽略屏蔽字段的提交值——对象字段置 null，
 *       <b>基本类型字段落类型零值</b>（D19）。</li>
 *   <li>{@link #backfillOne} / {@link #oldValue}：update 的 D14′ 分支①用旧领域对象同名字段值回填，
 *       广度优先下钻聚合内嵌对象，命中 record 值对象（如 Username）时取 {@code value()} 组件；
 *       {@link #canonical} 用同一套规范化做分支②的"同值"比对。</li>
 *   <li>{@link #readValue} / {@link #isUnsubmitted} / {@link #fieldType} / {@link #businessFieldNames}：
 *       三态判定要看的"这个字段带了值没有、什么类型、命令里有哪些业务字段"。</li>
 * </ul>
 * 审计字段（createBy 等）不在命令 DTO 内，天然不受影响。
 *
 * <h2>D19 废除的旧口径</h2>
 * 旧实现对 {@code field.getType().isPrimitive()} 直接 {@code continue}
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

    /** {@link #readValue} 的哨兵：字段在这类上根本不存在（区别于"存在但没赋值"）。 */
    static final Object ABSENT = new Object();

    private ColumnFieldIntrospector() {
    }

    
    
    
    /** 命令 DTO 上的业务字段名（去掉 static / synthetic），保持声明顺序。 */
    static List<String> businessFieldNames(Object command) {
        if (command == null) {
            return List.of();
        }
        List<String> names = new ArrayList<>();
        for (Field field : allFields(command.getClass())) {
            if (isBusinessField(field) && !names.contains(field.getName())) {
                names.add(field.getName());
            }
        }
        return names;
    }

    /**
     * 读命令对象上某个字段的提交值；字段不存在返回 {@link #ABSENT}（区别于"存在但为 null"）。
     */
    static Object readValue(Object command, String name) {
        if (command == null) {
            return ABSENT;
        }
        for (Field field : allFields(command.getClass())) {
            if (!isBusinessField(field) || !field.getName().equals(name)) {
                continue;
            }
            try {
                field.setAccessible(true);
                return field.get(command);
            } catch (ReflectiveOperationException | SecurityException ex) {
                log.warn("column read failed, field {}#{}: {}", command.getClass().getSimpleName(), name, ex.getMessage());
                return ABSENT;
            }
        }
        return ABSENT;
    }

    /**
     * D14′ 第一分支的判据：<b>前端压根没带这个 key</b> 时命令里留下的是什么。
     * 对象字段是 {@code null}；基本类型装不了 null，Jackson 不赋值就留在 java 默认值（0 / false / 0.0d / '\0'）。
     * <p>基本类型的"没带"与"真带了零值"在绑定后无法区分，一律按<b>没带</b>处理并回填旧值：
     * 这正是 D19 的口径（"装不了 null 的字段绝不允许落到 java 默认值把已有数据清掉"）。
     * 残余口子只有一个——有人显式把被叉的基本类型字段提交成零值，此时值是<b>被回填</b>而不是被拒绝，
     * 数据不会被改成攻击者指定的值，但也不会报错（已记进 05-进度，彻底关闭要绑定层记录提交键集合）。
     */
    static boolean isUnsubmitted(Object value, Class<?> fieldType) {
        if (value == null) {
            return true;
        }
        return fieldType.isPrimitive() && PRIMITIVE_ZERO_VALUES.get(fieldType) != null
                && PRIMITIVE_ZERO_VALUES.get(fieldType).equals(wrapAndCompare(value));
    }

    /** 基本类型零值比对用的规范化（char 的 '\0' 与 Character 装箱同型）。 */
    private static Object wrapAndCompare(Object value) {
        return value instanceof Character c ? c : value;
    }

    /**
     * create 的黑名单版忽略提交值：屏蔽集内的字段对象置 null、基本类型落类型零值（D19），
     * 屏蔽集外的字段一律不动 —— 黑名单语义下"没叉到的字段"就是正常可写字段。
     */
    static void stripHidden(Object command, Set<String> hiddenFields) {
        if (command == null || hiddenFields == null || hiddenFields.isEmpty()) {
            return;
        }
        for (Field field : allFields(command.getClass())) {
            if (!isBusinessField(field) || !hiddenFields.contains(field.getName())) {
                continue;
            }
            boolean primitive = field.getType().isPrimitive();
            try {
                field.setAccessible(true);
                field.set(command, primitive ? PRIMITIVE_ZERO_VALUES.get(field.getType()) : null);
            } catch (ReflectiveOperationException | SecurityException | IllegalArgumentException ex) {
                log.warn("column strip(hidden) failed, field {}#{}: {}", command.getClass().getSimpleName(), field.getName(), ex.getMessage());
            }
        }
    }

    /**
     * 取旧对象图上该字段的值（已按命令字段类型适配）；找不到返回 {@link #ABSENT}，
     * 与"旧值本身就是 null"区分开——三态判定的第二分支要用这个差别。
     */
    static Object oldValue(Object source, String name, Class<?> targetType) {
        if (source == null) {
            return ABSENT;
        }
        Lookup lookup = findValue(source, name, targetType);
        return lookup.found() ? lookup.value() : ABSENT;
    }

    /** 比对用的规范化：record 值对象（如 Username/Phone）取 value() 组件，其余原样。 */
    static Object canonical(Object value) {
        if (value == null || value == ABSENT || isSimple(value.getClass())) {
            return value;
        }
        try {
            Method accessor = value.getClass().getMethod("value");
            return accessor.invoke(value);
        } catch (ReflectiveOperationException | SecurityException ignored) {
            return value;
        }
    }

    /** 命令字段的 java 类型；字段不存在返回 {@code null}。 */
    static Class<?> fieldType(Object command, String name) {
        if (command == null) {
            return null;
        }
        for (Field field : allFields(command.getClass())) {
            if (isBusinessField(field) && field.getName().equals(name)) {
                return field.getType();
            }
        }
        return null;
    }

    /** 把旧值回填到命令的单个字段（D14′ 第一分支用）；找不到旧值或类型不兼容则保持原值。 */
    static void backfillOne(Object command, Object oldSource, String name) {
        if (command == null || oldSource == null) {
            return;
        }
        Class<?> type = fieldType(command, name);
        if (type == null) {
            return;
        }
        Lookup lookup = findValue(oldSource, name, type);
        if (!lookup.found()) {
            return;
        }
        Object value = lookup.value();
        if (value == null && type.isPrimitive()) {
            value = PRIMITIVE_ZERO_VALUES.get(type);
        }
        try {
            Field target = declaredField(command.getClass(), name);
            target.setAccessible(true);
            target.set(command, value);
        } catch (ReflectiveOperationException | SecurityException | IllegalArgumentException ex) {
            log.warn("column backfillOne failed, field {}#{}: {}", command.getClass().getSimpleName(), name, ex.getMessage());
        }
    }

    private static Field declaredField(Class<?> type, String name) {
        for (Class<?> current = type; current != null && current != Object.class; current = current.getSuperclass()) {
            try {
                return current.getDeclaredField(name);
            } catch (NoSuchFieldException ignored) {
                // 继续往父类找
            }
        }
        throw new IllegalArgumentException("no such field: " + name);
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
