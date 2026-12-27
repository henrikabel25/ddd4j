package com.ddd4j.domain;

import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.type.filter.AssignableTypeFilter;

import java.lang.reflect.Modifier;
import java.util.HashMap;
import java.util.Map;

public final class EventTypeMapping {

    private static final Map<String, Class<? extends DomainEvent>> MAP = scanEventTypes();

    private EventTypeMapping() {
    }

    public static Class<? extends DomainEvent> getEventTypeClass(String eventType) {
        return eventType == null ? null : MAP.get(eventType);
    }

    private static Map<String, Class<? extends DomainEvent>> scanEventTypes() {
        ClassPathScanningCandidateComponentProvider scanner =
                new ClassPathScanningCandidateComponentProvider(false);
        scanner.addIncludeFilter(new AssignableTypeFilter(DomainEvent.class));
        Map<String, Class<? extends DomainEvent>> map = new HashMap<>();
        for (BeanDefinition definition : scanner.findCandidateComponents(DomainEvent.class.getPackageName())) {
            String className = definition.getBeanClassName();
            if (className == null) {
                continue;
            }
            try {
                Class<?> type = Class.forName(className);
                if (type.isInterface() || Modifier.isAbstract(type.getModifiers())) {
                    continue;
                }
                Class<? extends DomainEvent> eventClass = type.asSubclass(DomainEvent.class);
                String eventType = eventClass.getSimpleName();
                Class<? extends DomainEvent> previous = map.put(eventType, eventClass);
                if (previous != null && previous != eventClass) {
                    throw new IllegalStateException("Duplicate event type: " + eventType
                            + " -> " + previous.getName() + ", " + eventClass.getName());
                }
            } catch (ClassNotFoundException e) {
                throw new IllegalStateException("Failed to load event class: " + className, e);
            }
        }
        return Map.copyOf(map);
    }
}
