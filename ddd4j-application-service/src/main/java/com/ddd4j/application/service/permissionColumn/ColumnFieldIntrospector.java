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

@Slf4j
final class ColumnFieldIntrospector {

    private static final int MAX_DEPTH = 6;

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

    static final Object ABSENT = new Object();

    private ColumnFieldIntrospector() {
    }

    
    
    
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

    static boolean isUnsubmitted(Object value, Class<?> fieldType) {
        if (value == null) {
            return true;
        }
        return fieldType.isPrimitive() && PRIMITIVE_ZERO_VALUES.get(fieldType) != null
                && PRIMITIVE_ZERO_VALUES.get(fieldType).equals(wrapAndCompare(value));
    }

    private static Object wrapAndCompare(Object value) {
        return value instanceof Character c ? c : value;
    }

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

    static Object oldValue(Object source, String name, Class<?> targetType) {
        if (source == null) {
            return ABSENT;
        }
        Lookup lookup = findValue(source, name, targetType);
        return lookup.found() ? lookup.value() : ABSENT;
    }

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
            }
        }
        throw new IllegalArgumentException("no such field: " + name);
    }

    
    /**
     * Finds the old value in the source object graph by field name: BFS, shallow first,
     * descending into complex fields and unwrapping record value objects.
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
            Object numeric = coerceNumber(value, targetType);
            return numeric != null ? Lookup.found(numeric) : Lookup.notFound();
        }
    }

    private static boolean matchesType(Object value, Class<?> targetType) {
        return targetType.isInstance(value) || wrap(targetType).isInstance(value);
    }

    private static Class<?> wrap(Class<?> type) {
        Class<?> wrapper = PRIMITIVE_WRAPPERS.get(type);
        return wrapper != null ? wrapper : type;
    }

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
