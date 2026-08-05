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
import java.util.Set;

/**
 * 列权限写路径字段反射工具：按命令 DTO 的 java 字段名操作命令对象（字段名与读路径剔除的 key 一致）。
 * strip（create）：白名单外字段置 null，忽略提交值；
 * backfill（update）：白名单外字段用旧领域对象同名字段值回填——广度优先递归下钻聚合内嵌对象，
 * 命中 record 值对象（如 Username）时自动取 value() 组件；类型不兼容或找不到同名字段时保留命令原值。
 * 审计字段（createBy 等）不在命令 DTO 内，天然不受影响。
 */
@Slf4j
final class ColumnFieldIntrospector {

    private static final int MAX_DEPTH = 6;

    private ColumnFieldIntrospector() {
    }

    /**
     * create：把命令中不在 visibleFields 的字段置 null（基本类型字段跳过，无法置 null）。
     */
    static void strip(Object command, Set<String> visibleFields) {
        if (command == null) {
            return;
        }
        for (Field field : allFields(command.getClass())) {
            if (!isBusinessField(field) || visibleFields.contains(field.getName()) || field.getType().isPrimitive()) {
                continue;
            }
            try {
                field.setAccessible(true);
                field.set(command, null);
            } catch (ReflectiveOperationException | SecurityException ex) {
                log.warn("column strip failed, field {}#{}: {}", command.getClass().getSimpleName(), field.getName(), ex.getMessage());
            }
        }
    }

    /**
     * update：把命令中不在 visibleFields 的字段用 oldSource（旧领域对象）的同名字段值回填；
     * 找不到同名值或类型不兼容时保留命令原值（fail-open）。
     */
    static void backfill(Object command, Object oldSource, Set<String> visibleFields) {
        if (command == null || oldSource == null) {
            return;
        }
        for (Field field : allFields(command.getClass())) {
            if (!isBusinessField(field) || visibleFields.contains(field.getName()) || field.getType().isPrimitive()) {
                continue;
            }
            Lookup lookup = findValue(oldSource, field.getName(), field.getType());
            if (!lookup.found()) {
                continue;
            }
            try {
                field.setAccessible(true);
                field.set(command, lookup.value());
            } catch (ReflectiveOperationException | SecurityException ex) {
                log.warn("column backfill failed, field {}#{}: {}", command.getClass().getSimpleName(), field.getName(), ex.getMessage());
            }
        }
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
     * 命中值的类型适配：直接兼容 / null 原样返回；record 值对象取 value() 组件；其余视为未找到（保留命令原值）。
     */
    private static Lookup adapt(Object value, Class<?> targetType) {
        if (value == null || targetType.isInstance(value)) {
            return Lookup.found(value);
        }
        try {
            Method accessor = value.getClass().getMethod("value");
            Object inner = accessor.invoke(value);
            if (inner == null || targetType.isInstance(inner)) {
                return Lookup.found(inner);
            }
        } catch (ReflectiveOperationException | SecurityException ignored) {
            // 无 value() 访问器或调用失败，按未找到处理
        }
        return Lookup.notFound();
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
