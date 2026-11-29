package com.ddd4j.application.service.permissionColumn;

import com.ddd4j.domain.permissionColumn.ColumnRuleAction;
import com.ddd4j.domain.permissionColumn.exception.PermissionColumnKeyMissingException;
import com.ddd4j.domain.permissionColumn.exception.PermissionColumnFieldLockedException;
import com.ddd4j.domain.menu.exception.MenuPermissionDeniedException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.MessageSource;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;

@Slf4j
@Component
@RequiredArgsConstructor
public class ColumnScopeWriteGuard {

    private final ColumnScopeResolver columnScopeResolver;
    private final ScanBaseline scanBaseline;

    @Autowired(required = false)
    private MessageSource messageSource;

    public Mono<Void> guardCreate(Class<?> commandType, Object command) {
        if (commandType == null || command == null) {
            return Mono.empty();
        }
        return Mono.fromRunnable(() -> requireConfirmedFields(commandType, command))
                .then(Mono.defer(() -> columnScopeResolver.resolveWrite(commandType, ColumnRuleAction.CREATE)))
                .doOnNext(hidden -> {
                    if (!hidden.isEmpty()) {
                        ColumnFieldIntrospector.stripHidden(command, hidden);
                        log.debug(message("log.permissionColumn.write.createIgnored", commandType.getSimpleName(), hidden));
                    }
                })
                .then();
    }

    public Mono<Void> requireUpdateKey(Class<?> commandType, Object command) {
        if (commandType == null || command == null) {
            return Mono.empty();
        }
        return Mono.fromRunnable(() -> requireLocatorKey(commandType, command)).then();
    }

    public Mono<Void> guardUpdate(Class<?> commandType, Object command, Object oldDomain) {
        if (commandType == null || command == null) {
            return Mono.empty();
        }
        return Mono.defer(() -> guardUpdateNow(commandType, command, oldDomain));
    }

    private Mono<Void> guardUpdateNow(Class<?> commandType, Object command, Object oldDomain) {
        requireConfirmedFields(commandType, command);
        if (oldDomain == null) {
            log.warn(message("log.permissionColumn.write.noOldDomain", commandType.getSimpleName()));
            return Mono.empty();
        }
        Set<String> struct = structFields(commandType);
        return columnScopeResolver.resolveWrite(commandType, ColumnRuleAction.UPDATE)
                .flatMap(hidden -> {
                    if (hidden.isEmpty()) {
                        return Mono.empty();
                    }
                    Set<String> guarded = withoutStructFields(struct, hidden);
                    if (!hasWritableBusinessField(command, struct, guarded)) {
                        log.warn(message("log.permissionColumn.write.allHidden",
                                hidden, commandType.getSimpleName()));
                        return Mono.error(new MenuPermissionDeniedException());
                    }
                    for (String field : guarded) {
                        Mono<Void> verdict = judgeField(commandType, command, oldDomain, field);
                        if (verdict != null) {
                            return verdict;
                        }
                    }
                    return Mono.empty();
                })
                .then();
    }

    private Mono<Void> judgeField(Class<?> commandType, Object command, Object oldDomain, String field) {
        Class<?> fieldType = ColumnFieldIntrospector.fieldType(command, field);
        if (fieldType == null) {
            return null;
        }
        Object submitted = ColumnFieldIntrospector.readValue(command, field);
        if (submitted == ColumnFieldIntrospector.ABSENT) {
            return null;
        }
        if (ColumnFieldIntrospector.isUnsubmitted(submitted, fieldType)) {
            ColumnFieldIntrospector.backfillOne(command, oldDomain, field);
            log.debug(message("log.permissionColumn.write.backfill", commandType.getSimpleName(), field));
            return null;
        }
        Object oldValue = ColumnFieldIntrospector.oldValue(oldDomain, field, fieldType);
        if (oldValue != ColumnFieldIntrospector.ABSENT
                && Objects.equals(ColumnFieldIntrospector.canonical(submitted), ColumnFieldIntrospector.canonical(oldValue))) {
            log.debug(message("log.permissionColumn.write.unchanged", commandType.getSimpleName(), field));
            return null;
        }
        log.warn(message("log.permissionColumn.write.denied",
                commandType.getSimpleName(), field, ColumnFieldIntrospector.canonical(submitted),
                oldValue == ColumnFieldIntrospector.ABSENT ? "<no old field with the same name>" : ColumnFieldIntrospector.canonical(oldValue)));
        return Mono.error(new PermissionColumnFieldLockedException(field));
    }

    private static void requireLocatorKey(Class<?> commandType, Object command) {
        Object id = ColumnFieldIntrospector.readValue(command, "id");
        if (id == ColumnFieldIntrospector.ABSENT) {
            return;
        }
        boolean missing = id == null || (id instanceof CharSequence text && text.toString().isBlank());
        if (missing) {
            throw new PermissionColumnKeyMissingException(commandType == null ? null : commandType.getSimpleName());
        }
    }

    private void requireConfirmedFields(Class<?> commandType, Object command) {
        List<String> names = ColumnFieldIntrospector.businessFieldNames(command);
        for (String name : names) {
            Class<?> fieldType = ColumnFieldIntrospector.fieldType(command, name);
            Object value = ColumnFieldIntrospector.readValue(command, name);
            if (value == ColumnFieldIntrospector.ABSENT
                    || ColumnFieldIntrospector.isUnsubmitted(value, fieldType)) {
                continue;
            }
            scanBaseline.requireConfirmed(commandType, name);
        }
    }

    private static boolean hasWritableBusinessField(Object command, Set<String> struct, Set<String> hidden) {
        for (String name : ColumnFieldIntrospector.businessFieldNames(command)) {
            if (!struct.contains(name) && !hidden.contains(name)) {
                return true;
            }
        }
        return false;
    }

    private static Set<String> withoutStructFields(Set<String> struct, Set<String> hidden) {
        Set<String> guarded = new LinkedHashSet<>(hidden);
        guarded.removeAll(struct);
        return guarded;
    }

    private Set<String> structFields(Class<?> commandType) {
        return scanBaseline.scanned(commandType).map(ScannedClass::structFields).orElse(Set.of());
    }

    private String message(String key, Object... args) {
        if (messageSource == null) {
            return key;
        }
        return messageSource.getMessage(key, args, (Locale) null);
    }
}
