package com.ddd4j.application.service.permissionColumn;

import com.ddd4j.domain.permissionColumn.ColumnRuleAction;
import com.ddd4j.domain.permissionColumn.exception.PermissionColumnKeyMissingException;
import com.ddd4j.domain.permissionColumn.exception.PermissionColumnFieldLockedException;
import com.ddd4j.domain.menu.exception.MenuPermissionDeniedException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

@Slf4j
@Component
@RequiredArgsConstructor
public class ColumnScopeWriteGuard {

    private final ColumnScopeResolver columnScopeResolver;
    private final ScanBaseline scanBaseline;

    public Mono<Void> guardCreate(Class<?> commandType, Object command) {
        if (commandType == null || command == null) {
            return Mono.empty();
        }
        return Mono.fromRunnable(() -> requireConfirmedFields(commandType, command))
                .then(Mono.defer(() -> columnScopeResolver.resolveWrite(commandType, ColumnRuleAction.CREATE)))
                .doOnNext(hidden -> {
                    if (!hidden.isEmpty()) {
                        ColumnFieldIntrospector.stripHidden(command, hidden);
                        log.debug("column scope create 忽略屏蔽字段提交值: {} {}", commandType.getSimpleName(), hidden);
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
            log.warn("column scope update 没有旧领域对象可比对（oldDomain=null），跳过三态, commandType={}",
                    commandType.getSimpleName());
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
                        log.warn("column scope write denied: 命令内业务字段全在屏蔽集（{}），拒绝整条 update, commandType={}",
                                hidden, commandType.getSimpleName());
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
            log.debug("column scope update 分支①（未提交）回填旧值: {}#{}", commandType.getSimpleName(), field);
            return null;
        }
        Object oldValue = ColumnFieldIntrospector.oldValue(oldDomain, field, fieldType);
        if (oldValue != ColumnFieldIntrospector.ABSENT
                && Objects.equals(ColumnFieldIntrospector.canonical(submitted), ColumnFieldIntrospector.canonical(oldValue))) {
            log.debug("column scope update 分支②（同值）放行: {}#{}", commandType.getSimpleName(), field);
            return null;
        }
        log.warn("column scope write denied: 字段 {}#{} 被叉且提交值与旧值不同，拒绝, submitted={}, old={}",
                commandType.getSimpleName(), field, ColumnFieldIntrospector.canonical(submitted),
                oldValue == ColumnFieldIntrospector.ABSENT ? "<无同名旧字段>" : ColumnFieldIntrospector.canonical(oldValue));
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
}
