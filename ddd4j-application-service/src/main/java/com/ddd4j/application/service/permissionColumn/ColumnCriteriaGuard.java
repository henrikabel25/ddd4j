package com.ddd4j.application.service.permissionColumn;

import com.ddd4j.domain.permissionColumn.exception.PermissionColumnCriteriaLockedException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.MessageSource;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

@Slf4j
@Component
@RequiredArgsConstructor
public class ColumnCriteriaGuard {

    private final ColumnScopeResolver columnScopeResolver;

    private final ScanBaseline scanBaseline;

    @Autowired(required = false)
    private MessageSource messageSource;

    public static Map<String, Object> conditions(Object... nameValuePairs) {
        Map<String, Object> conditions = new LinkedHashMap<>();
        if (nameValuePairs == null) {
            return conditions;
        }
        if (nameValuePairs.length % 2 != 0) {
            log.warn("column criteria conditions are not name/value pairs, treated as empty: length={}", nameValuePairs.length);
            return conditions;
        }
        for (int i = 0; i + 1 < nameValuePairs.length; i += 2) {
            if (nameValuePairs[i] instanceof String name && !name.isBlank()) {
                conditions.put(name, nameValuePairs[i + 1]);
            }
        }
        return conditions;
    }

    public Mono<Void> rejectIfHidden(Class<?> viewClass, Map<String, Object> conditions) {
        if (viewClass == null || conditions == null || conditions.isEmpty()) {
            return Mono.empty();
        }
        Set<String> submitted = submittedFieldNames(conditions);
        if (submitted.isEmpty()) {
            return Mono.empty();
        }
        Set<String> struct = scanBaseline.scanned(viewClass).map(ScannedClass::structFields).orElse(Set.of());
        return columnScopeResolver.resolveRead(Set.of(viewClass.getName()))
                .flatMap(scope -> {
                    if (scope.isEmpty()) {
                        return Mono.empty();
                    }
                    for (String field : submitted) {
                        if (!struct.contains(field) && scope.isHidden(viewClass, field)) {
                            log.warn(message("log.permissionColumn.criteria.denied",
                                    viewClass.getSimpleName(), field, conditions.get(field)));
                            return Mono.error(new PermissionColumnCriteriaLockedException(field));
                        }
                    }
                    return Mono.empty();
                })
                .then();
    }

    private static Set<String> submittedFieldNames(Map<String, Object> conditions) {
        Set<String> names = new LinkedHashSet<>();
        conditions.forEach((name, value) -> {
            if (!isUnsubmitted(value)) {
                names.add(name);
            }
        });
        return names;
    }

    private String message(String key, Object... args) {
        if (messageSource == null) {
            return key;
        }
        return messageSource.getMessage(key, args, (Locale) null);
    }

    private static boolean isUnsubmitted(Object value) {
        if (value == null) {
            return true;
        }
        if (value instanceof CharSequence text) {
            return text.toString().isBlank();
        }
        if (value instanceof Collection<?> collection) {
            return collection.isEmpty();
        }
        if (value instanceof Map<?, ?> map) {
            return map.isEmpty();
        }
        return value instanceof Object[] array && array.length == 0;
    }
}
