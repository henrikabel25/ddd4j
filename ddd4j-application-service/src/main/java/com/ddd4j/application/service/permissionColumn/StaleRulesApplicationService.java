package com.ddd4j.application.service.permissionColumn;

import com.ddd4j.application.service.common.WriteLookupQuerySupport;
import com.ddd4j.domain.CommandProcessor;
import com.ddd4j.domain.CommandProcessorRegister;
import com.ddd4j.domain.DomainEvent;
import com.ddd4j.domain.auth.ReactiveSecurityUtils;
import com.ddd4j.domain.event.ActionDomainEvent;
import com.ddd4j.domain.permissionColumn.PermissionColumnRuleBasicInfo;
import com.ddd4j.domain.permissionColumn.PermissionColumnRuleDomain;
import com.ddd4j.domain.permissionColumn.PermissionColumnRuleDomainRepository;
import com.ddd4j.domain.permissionColumn.commands.PermissionColumnRuleEventCommand;
import com.ddd4j.domain.permissionColumn.exception.PermissionColumnTargetClassInvalidException;
import com.ddd4j.infrastructure.cache.util.ReactiveRedisCacheHelper;
import com.ddd4j.infrastructure.persistence.EventSourcedAggregateStore;
import com.ddd4j.infrastructure.persistence.r2dbc.PermissionColumnRuleRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.MessageSource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.ReactiveTransactionManager;
import org.springframework.transaction.reactive.TransactionalOperator;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.function.Supplier;

@Slf4j
@Service
@RequiredArgsConstructor
public class StaleRulesApplicationService {

    private final PermissionColumnRuleRepository repository;
    private final ScanBaseline scanBaseline;

    @Autowired(required = false)
    private MessageSource messageSource;

    @Autowired(required = false)
    private PermissionColumnRuleDomainRepository domainRepository;

    @Autowired(required = false)
    private EventSourcedAggregateStore eventSourcedAggregateStore;

    @Autowired(required = false)
    private WriteLookupQuerySupport writeLookupQuerySupport;

    @Autowired(required = false)
    private ReactiveTransactionManager transactionManager;

    @Autowired(required = false)
    private ReactiveRedisCacheHelper reactiveRedisCacheHelper;

    private boolean eventMode() {
        return eventSourcedAggregateStore != null && domainRepository != null;
    }

    private <T> Mono<T> inTransaction(Supplier<Mono<T>> supplier) {
        if (transactionManager == null) {
            return supplier.get();
        }
        return TransactionalOperator.create(transactionManager).transactional(Mono.defer(supplier));
    }

    private Mono<Void> lockOwnerGuard() {
        return writeLookupQuerySupport == null ? Mono.empty() : writeLookupQuerySupport.lockOwnerGuard();
    }

    private Mono<Void> invalidateAfterCommit() {
        return Mono.defer(this::invalidateCaches);
    }

    private Mono<Void> invalidateCaches() {
        if (reactiveRedisCacheHelper == null) {
            return Mono.empty();
        }
        return reactiveRedisCacheHelper.deleteCache("col:scope:*").onErrorResume(e -> Mono.empty())
                .then(reactiveRedisCacheHelper.deleteCache("user:*:menuWithPermissions")
                        .onErrorResume(e -> Mono.empty()))
                .then(reactiveRedisCacheHelper.deleteCache("user:*:menuWithoutPermissions")
                        .onErrorResume(e -> Mono.empty()))
                .then(reactiveRedisCacheHelper.deleteCache("auth:user:detail:*")
                        .onErrorResume(e -> Mono.empty()));
    }

    private record LockTarget(String entityType, String lookupType, String lookupKey, Long entityId) {
        static LockTarget query(String entityType, String lookupType, Object lookupKey) {
            return new LockTarget(entityType, lookupType, String.valueOf(lookupKey), 0L);
        }

        static LockTarget marker(String entityType, Long entityId) {
            return new LockTarget(entityType, "ENTITY", "1", entityId);
        }
    }

    private Mono<Void> lockOrdered(List<LockTarget> targets) {
        if (writeLookupQuerySupport == null || targets == null || targets.isEmpty()) {
            return Mono.empty();
        }
        List<LockTarget> sorted = targets.stream()
                .filter(target -> target != null && target.entityType() != null
                        && target.lookupType() != null && target.lookupKey() != null
                        && target.entityId() != null)
                .distinct()
                .sorted(Comparator.comparing(LockTarget::entityType)
                        .thenComparing(LockTarget::lookupType)
                        .thenComparing(LockTarget::lookupKey)
                        .thenComparing(LockTarget::entityId))
                .toList();
        return Flux.fromIterable(sorted)
                .concatMap(target -> "ENTITY".equals(target.lookupType()) && target.entityId() > 0
                        ? writeLookupQuerySupport.lockEntityMarker(target.entityType(), target.entityId())
                        : writeLookupQuerySupport.lockQueryKey(target.entityType(), target.lookupType(),
                        target.lookupKey()))
                .then();
    }

    private static void addRuleLocks(List<LockTarget> locks, PermissionColumnRuleDomain domain) {
        if (domain == null) {
            return;
        }
        if (domain.getPermissionColumnRuleId() != null && domain.getPermissionColumnRuleId().value() != null) {
            locks.add(LockTarget.marker("PERMISSION_COLUMN", domain.getPermissionColumnRuleId().value()));
        }
        if (domain.getMenuId() != null) {
            locks.add(LockTarget.query("PERMISSION_COLUMN", "MENU", domain.getMenuId()));
        }
        PermissionColumnRuleBasicInfo info = domain.getPermissionColumnRuleBasicInfo();
        if (info == null) {
            return;
        }
        locks.add(LockTarget.query("PERMISSION_COLUMN", "TARGET", info.targetClass()));
        info.roleIds().forEach(id -> locks.add(LockTarget.query("PERMISSION_COLUMN", "SUBJECT_ROLE", id)));
        info.deptIds().forEach(id -> locks.add(LockTarget.query("PERMISSION_COLUMN", "SUBJECT_DEPT", id)));
        info.deptTreeIds().forEach(id -> locks.add(LockTarget.query("PERMISSION_COLUMN", "SUBJECT_DEPT", id)));
        info.postIds().forEach(id -> locks.add(LockTarget.query("PERMISSION_COLUMN", "SUBJECT_POST", id)));
        info.userIds().forEach(id -> locks.add(LockTarget.query("PERMISSION_COLUMN", "SUBJECT_USER", id)));
    }

    public Mono<Void> deleteStaleRules(String targetClass) {
        if (scanBaseline.knownClassNames().contains(targetClass)) {
            return Mono.error(new PermissionColumnTargetClassInvalidException(targetClass));
        }

        return ReactiveSecurityUtils.getCurrentUser()
                .flatMap(authUser -> {
                    log.info(message("log.permissionColumn.stale.deleted", targetClass, authUser.getUsername()));
                    if (eventMode()) {
                        if (writeLookupQuerySupport == null) {
                            return Mono.error(new IllegalStateException("Write lookup support is unavailable"));
                        }
                        return inTransaction(() -> doDeleteStaleRulesEvent(targetClass))
                                .then(invalidateAfterCommit());
                    }
                    return repository.findByTargetClassAndDeleteStatus(targetClass, false)
                            .flatMap(repository::delete)
                            .then();
                });
    }

    private Mono<Void> doDeleteStaleRulesEvent(String targetClass) {
        return writeLookupQuerySupport.columnRulesByTarget(targetClass)
                .flatMap(preDomains -> {
                    List<LockTarget> locks = new ArrayList<>();
                    locks.add(LockTarget.query("PERMISSION_COLUMN", "TARGET", targetClass));
                    preDomains.forEach(domain -> addRuleLocks(locks, domain));
                    return lockOwnerGuard()
                            .then(lockOrdered(locks))
                            .then(writeLookupQuerySupport.columnRulesByTarget(targetClass))
                            .flatMap(domains -> Flux.fromIterable(domains)
                                    .filter(domain -> domain.getPermissionColumnRuleBasicInfo() != null
                                            && !Boolean.TRUE.equals(domain.getDeleteStatus())
                                            && targetClass.equals(domain.getPermissionColumnRuleBasicInfo()
                                            .targetClass()))
                                    .concatMap(domain -> {
                                        Long id = domain.getPermissionColumnRuleId().value();
                                        PermissionColumnRuleEventCommand command = new PermissionColumnRuleEventCommand();
                                        command.setEventAction(ActionDomainEvent.WIPED);
                                        command.setEntityId(id);
                                        command.setId(id);
                                        CommandProcessor<PermissionColumnRuleDomain, PermissionColumnRuleEventCommand>
                                                processor = CommandProcessorRegister.mappingCommandProcessor(command);
                                        List<DomainEvent> events = processor.process(domain, command);
                                        for (DomainEvent event : events) {
                                            domain.apply(event);
                                        }
                                        return domainRepository.save(domain);
                                    })
                                    .then());
                });
    }

    public Mono<Void> migrateStaleRules(String oldTargetClass, String newTargetClass) {
        if (scanBaseline.knownClassNames().contains(oldTargetClass)) {
            return Mono.error(new PermissionColumnTargetClassInvalidException(oldTargetClass));
        }

        if (!scanBaseline.knownClassNames().contains(newTargetClass)) {
            return Mono.error(new PermissionColumnTargetClassInvalidException(newTargetClass));
        }

        return ReactiveSecurityUtils.getCurrentUser()
                .flatMap(authUser -> {
                    log.info(message("log.permissionColumn.stale.migrated", oldTargetClass, newTargetClass,
                            authUser.getUsername()));
                    if (eventMode()) {
                        if (writeLookupQuerySupport == null) {
                            return Mono.error(new IllegalStateException("Write lookup support is unavailable"));
                        }
                        return inTransaction(() -> doMigrateStaleRulesEvent(oldTargetClass, newTargetClass))
                                .then(invalidateAfterCommit());
                    }
                    return repository.findByTargetClassAndDeleteStatus(oldTargetClass, false)
                            .flatMap(rule -> {
                                rule.setTargetClass(newTargetClass);
                                return repository.save(rule);
                            })
                            .then();
                });
    }

    private Mono<Void> doMigrateStaleRulesEvent(String oldTargetClass, String newTargetClass) {
        return writeLookupQuerySupport.columnRulesByTarget(oldTargetClass)
                .flatMap(preDomains -> {
                    List<LockTarget> locks = new ArrayList<>();
                    locks.add(LockTarget.query("PERMISSION_COLUMN", "TARGET", oldTargetClass));
                    locks.add(LockTarget.query("PERMISSION_COLUMN", "TARGET", newTargetClass));
                    preDomains.forEach(domain -> addRuleLocks(locks, domain));
                    return lockOwnerGuard()
                            .then(lockOrdered(locks))
                            .then(writeLookupQuerySupport.columnRulesByTarget(oldTargetClass))
                            .flatMap(domains -> Flux.fromIterable(domains)
                                    .filter(domain -> domain.getPermissionColumnRuleBasicInfo() != null
                                            && !Boolean.TRUE.equals(domain.getDeleteStatus())
                                            && oldTargetClass.equals(domain.getPermissionColumnRuleBasicInfo()
                                            .targetClass()))
                                    .concatMap(domain -> {
                                        PermissionColumnRuleBasicInfo old =
                                                domain.getPermissionColumnRuleBasicInfo();
                                        PermissionColumnRuleBasicInfo migrated = PermissionColumnRuleBasicInfo.of(
                                                newTargetClass, old.action().name(), old.roleIds(), old.deptIds(),
                                                old.deptTreeIds(), old.postIds(), old.userIds(),
                                                old.excludedFieldNames());
                                        Long id = domain.getPermissionColumnRuleId().value();
                                        PermissionColumnRuleEventCommand command =
                                                new PermissionColumnRuleEventCommand();
                                        command.setEventAction(ActionDomainEvent.UPDATED);
                                        command.setEntityId(id);
                                        command.setId(id);
                                        command.setMenuId(domain.getMenuId());
                                        command.setTargetClass(migrated.targetClass());
                                        command.setAction(migrated.action().name());
                                        command.setRoleIds(migrated.roleIds());
                                        command.setDeptIds(migrated.deptIds());
                                        command.setDeptTreeIds(migrated.deptTreeIds());
                                        command.setPostIds(migrated.postIds());
                                        command.setUserIds(migrated.userIds());
                                        command.setExcludedFields(migrated.excludedFieldNames());
                                        CommandProcessor<PermissionColumnRuleDomain, PermissionColumnRuleEventCommand>
                                                processor = CommandProcessorRegister.mappingCommandProcessor(command);
                                        List<DomainEvent> events = processor.process(domain, command);
                                        for (DomainEvent event : events) {
                                            domain.apply(event);
                                        }
                                        return domainRepository.save(domain);
                                    })
                                    .then());
                });
    }

    private String message(String key, Object... args) {
        if (messageSource == null) {
            return key;
        }
        return messageSource.getMessage(key, args, (Locale) null);
    }
}
