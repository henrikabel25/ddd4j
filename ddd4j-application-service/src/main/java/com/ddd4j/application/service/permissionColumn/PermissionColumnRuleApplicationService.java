package com.ddd4j.application.service.permissionColumn;

import com.ddd4j.application.service.common.WriteLookupQuerySupport;
import com.ddd4j.domain.CommandProcessor;
import com.ddd4j.domain.CommandProcessorRegister;
import com.ddd4j.domain.DomainEvent;
import com.ddd4j.domain.permissionColumn.commands.PermissionColumnRuleEventCommand;
import com.ddd4j.application.service.permissionColumn.dto.PermissionColumnRuleCommand;
import com.ddd4j.application.service.permissionColumn.dto.SaveMenuRulesCommand;
import com.ddd4j.application.service.role.OwnerRoleChecker;
import com.ddd4j.domain.auth.ReactiveSecurityUtils;
import com.ddd4j.domain.datasource.DataSourceRoute;
import com.ddd4j.domain.event.ActionDomainEvent;
import com.ddd4j.domain.menu.exception.MenuPermissionDeniedException;
import com.ddd4j.domain.permissionColumn.ColumnRuleAction;
import com.ddd4j.domain.permissionColumn.ColumnRuleCoordinate;
import com.ddd4j.domain.permissionColumn.DeletePermissionColumnRuleDomainService;
import com.ddd4j.domain.permissionColumn.PermissionColumnRuleBasicInfo;
import com.ddd4j.domain.permissionColumn.PermissionColumnRuleDomain;
import com.ddd4j.domain.permissionColumn.PermissionColumnRuleDomainFactory;
import com.ddd4j.domain.permissionColumn.PermissionColumnRuleDomainRepository;
import com.ddd4j.domain.permissionColumn.PermissionColumnRuleId;
import com.ddd4j.domain.permissionColumn.RestorePermissionColumnRuleDomainService;
import com.ddd4j.domain.permissionColumn.WipePermissionColumnRuleDomainService;
import com.ddd4j.domain.permissionColumn.exception.PermissionColumnMenuIdNullException;
import com.ddd4j.domain.permissionColumn.exception.PermissionColumnMenuNotFoundException;
import com.ddd4j.domain.permissionColumn.exception.PermissionColumnMenuNotPageException;
import com.ddd4j.domain.permissionColumn.exception.PermissionColumnNotFoundException;
import com.ddd4j.domain.permissionColumn.exception.PermissionColumnRequiredFieldMissingException;
import com.ddd4j.domain.permissionColumn.exception.PermissionColumnRuleDuplicateException;
import com.ddd4j.domain.permissionColumn.exception.PermissionColumnTargetClassInvalidException;
import com.ddd4j.domain.permissionColumn.exception.PermissionColumnVersionConflictException;
import com.ddd4j.infrastructure.cache.util.ReactiveRedisCacheHelper;
import com.ddd4j.infrastructure.persistence.EventSourcedAggregateStore;
import com.ddd4j.infrastructure.persistence.entity.PermissionColumnRuleEntity;
import com.ddd4j.infrastructure.persistence.r2dbc.PermissionColumnRuleRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.MessageSource;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.ReactiveTransactionManager;
import org.springframework.transaction.reactive.TransactionalOperator;
import org.springframework.transaction.reactive.TransactionSynchronization;
import org.springframework.transaction.reactive.TransactionSynchronizationManager;
import org.springframework.util.CollectionUtils;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Supplier;

@Slf4j
@Service
@RequiredArgsConstructor
public class PermissionColumnRuleApplicationService {

    private final PermissionColumnRuleDomainRepository permissionColumnRuleDomainRepository;

    private final PermissionColumnRuleDomainFactory permissionColumnRuleDomainFactory;

    private final DeletePermissionColumnRuleDomainService deletePermissionColumnRuleDomainService;

    private final RestorePermissionColumnRuleDomainService restorePermissionColumnRuleDomainService;

    private final WipePermissionColumnRuleDomainService wipePermissionColumnRuleDomainService;

    private final PermissionColumnRuleRepository permissionColumnRuleRepository;

    private final ReactiveRedisCacheHelper reactiveRedisCacheHelper;

    private final ScanBaseline scanBaseline;

    private final RuleSubjectFingerprint fingerprint;

    private final OwnerRoleChecker ownerRoleChecker;

    private final ColumnInventoryScanner columnInventoryScanner;

    private final ColumnConsoleScopeGuard consoleScopeGuard;

    private final ObjectMapper objectMapper;

    private final MessageSource messageSource;

    @Autowired(required = false)
    private EventSourcedAggregateStore eventSourcedAggregateStore;

    @Autowired(required = false)
    private WriteLookupQuerySupport writeLookupQuerySupport;

    @Autowired(required = false)
    private ReactiveTransactionManager transactionManager;

    private static final int MENU_TYPE_PAGE = 2;

    private static final TypeReference<List<String>> STRING_LIST = new TypeReference<>() {
    };

    private boolean eventMode() {
        return eventSourcedAggregateStore != null;
    }

    private <T> Mono<T> inTransaction(Supplier<Mono<T>> supplier) {
        if (transactionManager == null) {
            return supplier.get();
        }
        return TransactionalOperator.create(transactionManager).transactional(Mono.defer(supplier));
    }

    private Mono<Void> invalidateAfterCommit() {
        return TransactionSynchronizationManager.forCurrentTransaction()
                .map(manager -> {
                    if (manager.isSynchronizationActive()) {
                        manager.registerSynchronization(new TransactionSynchronization() {
                            @Override
                            public Mono<Void> afterCommit() {
                                return invalidateGrantCaches().onErrorResume(e -> Mono.empty());
                            }
                        });
                        return true;
                    }
                    return false;
                })
                .onErrorResume(e -> Mono.just(false))
                .defaultIfEmpty(false)
                .flatMap(registered -> registered ? Mono.empty() : invalidateGrantCaches());
    }

    private record LockTarget(String entityType, String lookupType, String lookupKey, Long entityId) {
        static LockTarget query(String entityType, String lookupType, Object lookupKey) {
            return new LockTarget(entityType, lookupType, String.valueOf(lookupKey), 0L);
        }

        static LockTarget marker(String entityType, Long entityId) {
            return new LockTarget(entityType, "ENTITY", "1", entityId);
        }
    }

    private Mono<Void> lockOwnerGuard() {
        return writeLookupQuerySupport == null ? Mono.empty() : writeLookupQuerySupport.lockOwnerGuard();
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

    private static void addMarkerLock(List<LockTarget> locks, PermissionColumnRuleDomain domain) {
        if (domain == null || domain.getPermissionColumnRuleId() == null
                || domain.getPermissionColumnRuleId().value() == null) {
            return;
        }
        locks.add(LockTarget.marker("PERMISSION_COLUMN", domain.getPermissionColumnRuleId().value()));
    }

    private static void addSubjectLocks(List<LockTarget> locks, PermissionColumnRuleBasicInfo info) {
        if (info == null) {
            return;
        }
        info.roleIds().forEach(id -> locks.add(LockTarget.query("PERMISSION_COLUMN", "SUBJECT_ROLE", id)));
        info.deptIds().forEach(id -> locks.add(LockTarget.query("PERMISSION_COLUMN", "SUBJECT_DEPT", id)));
        info.deptTreeIds().forEach(id -> locks.add(LockTarget.query("PERMISSION_COLUMN", "SUBJECT_DEPT", id)));
        info.postIds().forEach(id -> locks.add(LockTarget.query("PERMISSION_COLUMN", "SUBJECT_POST", id)));
        info.userIds().forEach(id -> locks.add(LockTarget.query("PERMISSION_COLUMN", "SUBJECT_USER", id)));
    }

    private static void addBasicInfoLocks(List<LockTarget> locks, PermissionColumnRuleBasicInfo info) {
        if (info == null) {
            return;
        }
        locks.add(LockTarget.query("PERMISSION_COLUMN", "TARGET", info.targetClass()));
        addSubjectLocks(locks, info);
    }

    private static void addRuleLocks(List<LockTarget> locks, PermissionColumnRuleDomain domain) {
        if (domain == null) {
            return;
        }
        addMarkerLock(locks, domain);
        if (domain.getMenuId() != null) {
            locks.add(LockTarget.query("PERMISSION_COLUMN", "MENU", domain.getMenuId()));
        }
        addBasicInfoLocks(locks, domain.getPermissionColumnRuleBasicInfo());
    }

    private Mono<Void> requireActivePageMenu(Long menuId) {
        if (writeLookupQuerySupport == null) {
            return Mono.error(new IllegalStateException("Write lookup support is unavailable"));
        }
        if (menuId == null) {
            return Mono.error(new PermissionColumnMenuIdNullException());
        }
        return writeLookupQuerySupport.loadMenu(menuId)
                .switchIfEmpty(Mono.error(new PermissionColumnMenuNotFoundException()))
                .flatMap(menu -> {
                    if (menu.getMenuId() == null || !menuId.equals(menu.getMenuId().value())
                            || Boolean.TRUE.equals(menu.getDeleteStatus())
                            || menu.getMenuExtendInfo() == null) {
                        return Mono.error(new PermissionColumnMenuNotFoundException());
                    }
                    if (!Integer.valueOf(MENU_TYPE_PAGE).equals(menu.getMenuExtendInfo().menuType())) {
                        return Mono.error(new PermissionColumnMenuNotPageException());
                    }
                    return Mono.empty();
                });
    }

    public Mono<String> refreshBaseline(Locale locale) {
        return ReactiveSecurityUtils.getCurrentUserId()
                .flatMap(ownerRoleChecker::hasOwnerRole)
                .flatMap(isOwner -> {
                    if (!Boolean.TRUE.equals(isOwner)) {
                        return Mono.error(new AccessDeniedException("Only owner roles can refresh the column inventory"));
                    }
                    return columnInventoryScanner.refreshExclusive()
                            .map(result -> messageSource.getMessage(
                                    "message.permissionColumn.refreshBaseline.success",
                                    new Object[]{result.viewCount(), result.commandCount()}, locale));
                });
    }

    public Mono<Long> create(PermissionColumnRuleCommand command) {
        return Mono.defer(() -> {
            PermissionColumnRuleBasicInfo basicInfo = toBasicInfo(command.getTargetClass(), command.getAction(),
                    command.getRoleIds(), command.getDeptIds(), command.getDeptTreeIds(), command.getPostIds(),
                    command.getUserIds(), command.getExcludedFields());
            validateAgainstBaseline(basicInfo.coordinate(), List.of(basicInfo));
            return consoleScopeGuard.isOwner().flatMap(owner -> {
                Mono<PermissionColumnRuleBasicInfo> effective = owner
                        ? Mono.just(basicInfo)
                        : consoleScopeGuard.requireClassAccess(basicInfo.targetClass())
                                .then(consoleScopeGuard.visibleFields(basicInfo.targetClass()))
                                .map(visible -> boundFields(basicInfo, null, visible));
                return effective.flatMap(info -> {
                    if (!eventMode()) {
                        return requireSubjectKeyFreeForTarget(info.targetClass(), info.action(),
                                Set.of(), List.of(info))
                                .then(Mono.defer(() -> newDomain(info)))
                                .flatMap(permissionColumnRuleDomainRepository::save)
                                .flatMap(id -> invalidateGrantCaches().thenReturn(id));
                    }
                    return newDomain(info).flatMap(domain -> {
                        List<LockTarget> locks = new ArrayList<>();
                        addBasicInfoLocks(locks, info);
                        addMarkerLock(locks, domain);
                        return inTransaction(() -> lockOwnerGuard()
                                .then(lockOrdered(locks))
                                .then(requireSubjectKeyFreeForTarget(info.targetClass(), info.action(),
                                        Set.of(), List.of(info)))
                                .then(permissionColumnRuleDomainRepository.save(domain)))
                                .flatMap(id -> invalidateAfterCommit().thenReturn(id));
                    });
                });
            });
        });
    }

    public Mono<Void> update(PermissionColumnRuleCommand command) {
        return Mono.defer(() -> {
            PermissionColumnRuleBasicInfo basicInfo = toBasicInfo(command.getTargetClass(), command.getAction(),
                    command.getRoleIds(), command.getDeptIds(), command.getDeptTreeIds(), command.getPostIds(),
                    command.getUserIds(), command.getExcludedFields());
            validateAgainstBaseline(basicInfo.coordinate(), List.of(basicInfo));
            if (eventMode()) {
                return doUpdateEvent(command.getId(), basicInfo);
            }
            return permissionColumnRuleDomainRepository.load(new PermissionColumnRuleId(command.getId()))
                    .switchIfEmpty(Mono.error(new PermissionColumnNotFoundException()))
                    .flatMap(domain -> consoleScopeGuard.isOwner().flatMap(owner -> {
                        Mono<PermissionColumnRuleBasicInfo> effective = owner
                                ? Mono.just(basicInfo)
                                : consoleScopeGuard.requireClassAccess(basicInfo.targetClass())
                                        .then(consoleScopeGuard.visibleFields(basicInfo.targetClass()))
                                        .map(visible -> boundFields(basicInfo,
                                                domain.getPermissionColumnRuleBasicInfo(), visible));
                        return effective.flatMap(info -> requireSubjectKeyFreeForTarget(info.targetClass(),
                                info.action(), Set.of(domain.getPermissionColumnRuleId().value()), List.of(info))
                                .thenReturn(info));
                    }).flatMap(info -> {
                        domain.update(info);
                        return permissionColumnRuleDomainRepository.save(domain);
                    })).then(invalidateGrantCaches());
        });
    }

    private Mono<Void> doUpdateEvent(Long ruleId, PermissionColumnRuleBasicInfo basicInfo) {
        if (writeLookupQuerySupport == null) {
            return Mono.error(new IllegalStateException("Write lookup support is unavailable"));
        }
        return inTransaction(() -> permissionColumnRuleDomainRepository.load(new PermissionColumnRuleId(ruleId))
                .switchIfEmpty(Mono.error(new PermissionColumnNotFoundException()))
                .flatMap(pre -> {
                    if (Boolean.TRUE.equals(pre.getDeleteStatus())
                            || pre.getPermissionColumnRuleBasicInfo() == null) {
                        return Mono.error(new PermissionColumnNotFoundException());
                    }
                    List<LockTarget> locks = new ArrayList<>();
                    addMarkerLock(locks, pre);
                    addRuleLocks(locks, pre);
                    addBasicInfoLocks(locks, basicInfo);
                    return lockOwnerGuard()
                            .then(lockOrdered(locks))
                            .then(permissionColumnRuleDomainRepository.load(
                                    new PermissionColumnRuleId(ruleId)))
                            .switchIfEmpty(Mono.error(new PermissionColumnNotFoundException()))
                            .flatMap(domain -> {
                                if (Boolean.TRUE.equals(domain.getDeleteStatus())
                                        || domain.getPermissionColumnRuleBasicInfo() == null) {
                                    return Mono.error(new PermissionColumnNotFoundException());
                                }
                                return consoleScopeGuard.isOwner().flatMap(owner -> {
                                    Mono<PermissionColumnRuleBasicInfo> effective = owner
                                            ? Mono.just(basicInfo)
                                            : consoleScopeGuard.requireClassAccess(basicInfo.targetClass())
                                                    .then(consoleScopeGuard.visibleFields(basicInfo.targetClass()))
                                                    .map(visible -> boundFields(basicInfo,
                                                            domain.getPermissionColumnRuleBasicInfo(), visible));
                                    return effective.flatMap(info -> requireSubjectKeyFreeForTarget(
                                            info.targetClass(), info.action(), Set.of(ruleId), List.of(info))
                                            .then(Mono.defer(() -> {
                                                PermissionColumnRuleEventCommand eventCommand =
                                                        toEventCommand(info, domain.getMenuId());
                                                eventCommand.setEventAction(ActionDomainEvent.UPDATED);
                                                eventCommand.setEntityId(ruleId);
                                                eventCommand.setId(ruleId);
                                                CommandProcessor<PermissionColumnRuleDomain,
                                                        PermissionColumnRuleEventCommand> processor =
                                                        CommandProcessorRegister.mappingCommandProcessor(eventCommand);
                                                List<DomainEvent> events = processor.process(domain, eventCommand);
                                                for (DomainEvent event : events) {
                                                    domain.apply(event);
                                                }
                                                return permissionColumnRuleDomainRepository.save(domain);
                                            })));
                                });
                            });
                }))
                .then(invalidateAfterCommit());
    }

    /**
     * D21③ on a single rule: submitted hidden fields must already be stored on it (no new hidden
     * fields), and stored hidden fields the operator cannot see are filled back, never dropped.
     */
    private PermissionColumnRuleBasicInfo boundFields(PermissionColumnRuleBasicInfo desired,
                                                      PermissionColumnRuleBasicInfo stored,
                                                      Set<String> visible) {
        Set<String> hidden = hiddenFields(desired.targetClass(), visible);
        if (hidden.isEmpty()) {
            return desired;
        }
        List<String> submittedHidden = desired.excludedFieldNames().stream().filter(hidden::contains).toList();
        List<String> storedHidden = stored == null ? List.of()
                : stored.excludedFieldNames().stream().filter(hidden::contains).toList();
        if (!storedHidden.containsAll(submittedHidden)) {
            throw new MenuPermissionDeniedException();
        }
        LinkedHashSet<String> merged = new LinkedHashSet<>(desired.excludedFieldNames());
        merged.addAll(storedHidden);
        return new PermissionColumnRuleBasicInfo(desired.coordinate(), desired.roleIds(), desired.deptIds(),
                desired.deptTreeIds(), desired.postIds(), desired.userIds(),
                desired.coordinate().excludedFields(new ArrayList<>(merged)));
    }

    private Set<String> hiddenFields(String targetClass, Set<String> visible) {
        Set<String> hidden = new LinkedHashSet<>(scanBaseline.scanned(targetClass)
                .map(ScannedClass::fieldNamesAsSet).orElse(Set.of()));
        hidden.removeAll(visible == null ? Set.of() : visible);
        return hidden;
    }

    private Mono<PermissionColumnRuleDomain> newDomain(PermissionColumnRuleBasicInfo basicInfo) {
        PermissionColumnRuleDomain domain = permissionColumnRuleDomainFactory.newInstance(basicInfo);
        if (eventMode()) {
            PermissionColumnRuleEventCommand eventCommand = toEventCommand(basicInfo, null);
            eventCommand.setEventAction(ActionDomainEvent.CREATED);
            CommandProcessor<PermissionColumnRuleDomain, PermissionColumnRuleEventCommand> processor =
                    CommandProcessorRegister.mappingCommandProcessor(eventCommand);
            List<DomainEvent> events = processor.process(domain, eventCommand);
            for (DomainEvent event : events) {
                domain.apply(event);
            }
        } else {
            domain.create();
        }
        return Mono.just(domain);
    }

    private PermissionColumnRuleEventCommand toEventCommand(PermissionColumnRuleBasicInfo info, Long menuId) {
        PermissionColumnRuleEventCommand command = new PermissionColumnRuleEventCommand();
        command.setMenuId(menuId);
        command.setTargetClass(info.targetClass());
        command.setAction(info.action().name());
        command.setRoleIds(info.roleIds());
        command.setDeptIds(info.deptIds());
        command.setDeptTreeIds(info.deptTreeIds());
        command.setPostIds(info.postIds());
        command.setUserIds(info.userIds());
        command.setExcludedFields(info.excludedFieldNames());
        return command;
    }

    private record GuardResult(boolean owner, Set<String> visibleFields) {
    }

    public Mono<Void> saveByMenu(Long menuId, SaveMenuRulesCommand command) {
        Mono<GuardResult> guard = consoleScopeGuard.isOwner().flatMap(owner -> {
            Mono<Void> access = owner ? Mono.empty()
                    : consoleScopeGuard.requireClassAccess(command.getTargetClass());
            Mono<Set<String>> visible = owner ? Mono.just(Set.of())
                    : consoleScopeGuard.visibleFields(command.getTargetClass());
            return access.then(visible)
                    .map(visibleFields -> new GuardResult(owner, visibleFields));
        });
        return guard.flatMap(result -> doSaveByMenu(menuId, command, result.owner(), result.visibleFields()))
                .then(invalidateAfterCommit());
    }

    private Mono<Void> doSaveByMenu(Long menuId, SaveMenuRulesCommand command, boolean owner, Set<String> visible) {
        ColumnRuleCoordinate coordinate = ColumnRuleCoordinate.of(command.getTargetClass(), command.getAction());
        List<SaveMenuRulesCommand.RuleItem> rules = command.getRules() == null ? List.of() : command.getRules();

        Set<Long> seenIds = new HashSet<>();
        for (SaveMenuRulesCommand.RuleItem rule : rules) {
            if (rule.getId() != null && !seenIds.add(rule.getId())) {
                return Mono.error(new PermissionColumnRuleDuplicateException());
            }
        }

        List<PermissionColumnRuleBasicInfo> desiredList = new ArrayList<>();
        for (SaveMenuRulesCommand.RuleItem rule : rules) {
            desiredList.add(toBasicInfo(coordinate, rule));
        }
        validateAgainstBaseline(coordinate, desiredList);

        Map<Long, PermissionColumnRuleBasicInfo> desiredById = new HashMap<>();
        List<PermissionColumnRuleBasicInfo> desiredNew = new ArrayList<>();
        for (int i = 0; i < rules.size(); i++) {
            PermissionColumnRuleBasicInfo basicInfo = desiredList.get(i);
            Long id = rules.get(i).getId();
            if (id == null) {
                desiredNew.add(basicInfo);
            } else {
                desiredById.put(id, basicInfo);
            }
        }

        if (eventMode()) {
            return doSaveByMenuEvent(menuId, command, coordinate, desiredList, desiredById, desiredNew, owner, visible);
        }
        return permissionColumnRuleRepository
                .lockIdsByTargetClassAndAction(coordinate.targetClass(), coordinate.action().name()).collectList()
                .then(permissionColumnRuleRepository
                        .findByTargetClassAndDeleteStatus(coordinate.targetClass(), false).collectList())
                .flatMap(rowsOf -> {
                    List<PermissionColumnRuleEntity> groupRows = fingerprint.groupRows(rowsOf,
                            coordinate.action(), command.getSubjectKey());
                    if (!RuleVersionStamp.of(groupRows).equals(command.getVersion())) {
                        return Mono.<Void>error(new PermissionColumnVersionConflictException());
                    }
                    Set<Long> groupIds = new HashSet<>();
                    groupRows.forEach(row -> groupIds.add(row.getId()));
                    Set<String> taken = takenKeys(rowsOf, coordinate.action(), groupIds);
                    requireSubjectKeyFree(taken, desiredList);
                    if (!owner) {
                        applyGroupFieldUpperBound(coordinate.targetClass(), visible, desiredById, desiredNew, groupRows);
                    }
                    return Flux.fromIterable(groupRows)
                            .map(PermissionColumnRuleEntity::getId)
                            .flatMap(id -> permissionColumnRuleDomainRepository.load(new PermissionColumnRuleId(id))
                                    .switchIfEmpty(Mono.empty()))
                            .collectList()
                            .flatMap(existing -> eventMode()
                                    ? replaceGroupEvent(menuId, desiredById, desiredNew, existing)
                                    : replaceGroup(desiredById, desiredNew, existing));
                });
    }

    private Mono<Boolean> requireSubjectKeyFreeForTarget(String targetClass, ColumnRuleAction action,
                                                          Set<Long> exceptIds,
                                                          List<PermissionColumnRuleBasicInfo> desiredList) {
        if (eventMode()) {
            return writeLookupQuerySupport.columnRulesByTarget(targetClass)
                    .map(domains -> {
                        Set<String> taken = takenKeysFromDomains(domains, targetClass, action, exceptIds);
                        requireSubjectKeyFree(taken, desiredList);
                        return Boolean.TRUE;
                    });
        }
        return permissionColumnRuleRepository.findByTargetClassAndDeleteStatus(targetClass, false)
                .collectList()
                .map(rows -> {
                    requireSubjectKeyFree(takenKeys(rows, action, exceptIds), desiredList);
                    return Boolean.TRUE;
                });
    }

    private Set<String> takenKeysFromDomains(List<PermissionColumnRuleDomain> domains, String targetClass,
                                             ColumnRuleAction action, Set<Long> exceptIds) {
        Set<String> taken = new LinkedHashSet<>();
        for (PermissionColumnRuleDomain domain : domains) {
            if (Boolean.TRUE.equals(domain.getDeleteStatus())
                    || domain.getPermissionColumnRuleBasicInfo() == null) {
                continue;
            }
            PermissionColumnRuleBasicInfo info = domain.getPermissionColumnRuleBasicInfo();
            if (!targetClass.equals(info.targetClass()) || info.action() != action) {
                continue;
            }
            Long id = domain.getPermissionColumnRuleId() == null
                    ? null : domain.getPermissionColumnRuleId().value();
            if (id != null && exceptIds.contains(id)) {
                continue;
            }
            taken.add(info.subjectKey());
        }
        return taken;
    }

    private Mono<Void> doSaveByMenuEvent(Long menuId, SaveMenuRulesCommand command,
                                         ColumnRuleCoordinate coordinate,
                                         List<PermissionColumnRuleBasicInfo> desiredList,
                                         Map<Long, PermissionColumnRuleBasicInfo> desiredById,
                                         List<PermissionColumnRuleBasicInfo> desiredNew,
                                         boolean owner, Set<String> visible) {
        if (writeLookupQuerySupport == null) {
            return Mono.error(new IllegalStateException("Write lookup support is unavailable"));
        }
        if (menuId == null) {
            return Mono.error(new PermissionColumnMenuIdNullException());
        }
        return inTransaction(() -> writeLookupQuerySupport.columnRulesByTarget(coordinate.targetClass())
                .flatMap(preRows -> {
                    List<LockTarget> locks = new ArrayList<>();
                    locks.add(LockTarget.query("PERMISSION_COLUMN", "MENU", menuId));
                    locks.add(LockTarget.query("PERMISSION_COLUMN", "TARGET", coordinate.targetClass()));
                    desiredList.forEach(info -> addSubjectLocks(locks, info));
                    preRows.forEach(domain -> addRuleLocks(locks, domain));
                    return lockOwnerGuard()
                            .then(lockOrdered(locks))
                            .then(requireActivePageMenu(menuId))
                            .then(writeLookupQuerySupport.columnRulesByTarget(coordinate.targetClass()))
                            .flatMap(domains -> {
                                List<PermissionColumnRuleDomain> rowsOf = domains.stream()
                                        .filter(domain -> !Boolean.TRUE.equals(domain.getDeleteStatus()))
                                        .filter(domain -> domain.getPermissionColumnRuleBasicInfo() != null)
                                        .filter(domain -> coordinate.targetClass().equals(
                                                domain.getPermissionColumnRuleBasicInfo().targetClass()))
                                        .toList();
                                List<PermissionColumnRuleDomain> groupDomains = fingerprint.groupDomains(rowsOf,
                                        coordinate.action(), command.getSubjectKey());
                                if (!RuleVersionStamp.ofDomains(groupDomains).equals(command.getVersion())) {
                                    return Mono.<Void>error(new PermissionColumnVersionConflictException());
                                }
                                Set<Long> groupIds = new HashSet<>();
                                groupDomains.forEach(domain ->
                                        groupIds.add(domain.getPermissionColumnRuleId().value()));
                                Set<String> taken = takenKeysFromDomains(rowsOf, coordinate.targetClass(),
                                        coordinate.action(), groupIds);
                                requireSubjectKeyFree(taken, desiredList);
                                if (!owner) {
                                    applyGroupFieldUpperBoundDomains(coordinate.targetClass(), visible, desiredById,
                                            desiredNew, groupDomains);
                                }
                                return replaceGroupEvent(menuId, desiredById, desiredNew, groupDomains);
                            });
                }));
    }

    private void applyGroupFieldUpperBoundDomains(String targetClass, Set<String> visible,
                                                  Map<Long, PermissionColumnRuleBasicInfo> desiredById,
                                                  List<PermissionColumnRuleBasicInfo> desiredNew,
                                                  List<PermissionColumnRuleDomain> groupDomains) {
        Set<String> hidden = hiddenFields(targetClass, visible);
        if (hidden.isEmpty()) {
            return;
        }
        for (PermissionColumnRuleBasicInfo info : desiredNew) {
            if (info.excludedFieldNames().stream().anyMatch(hidden::contains)) {
                throw new MenuPermissionDeniedException();
            }
        }
        Map<Long, PermissionColumnRuleDomain> storedById = new HashMap<>();
        for (PermissionColumnRuleDomain domain : groupDomains) {
            storedById.put(domain.getPermissionColumnRuleId().value(), domain);
        }
        for (Map.Entry<Long, PermissionColumnRuleBasicInfo> entry : desiredById.entrySet()) {
            PermissionColumnRuleDomain storedRow = storedById.get(entry.getKey());
            List<String> storedHidden = storedRow == null
                    || storedRow.getPermissionColumnRuleBasicInfo() == null ? List.of()
                    : storedRow.getPermissionColumnRuleBasicInfo().excludedFieldNames().stream()
                            .filter(hidden::contains).toList();
            PermissionColumnRuleBasicInfo desired = entry.getValue();
            List<String> submittedHidden = desired.excludedFieldNames().stream().filter(hidden::contains).toList();
            if (!storedHidden.containsAll(submittedHidden)) {
                throw new MenuPermissionDeniedException();
            }
            LinkedHashSet<String> merged = new LinkedHashSet<>(desired.excludedFieldNames());
            merged.addAll(storedHidden);
            if (merged.size() != desired.excludedFieldNames().size()) {
                entry.setValue(new PermissionColumnRuleBasicInfo(desired.coordinate(), desired.roleIds(),
                        desired.deptIds(), desired.deptTreeIds(), desired.postIds(), desired.userIds(),
                        desired.coordinate().excludedFields(new ArrayList<>(merged))));
            }
        }
        for (PermissionColumnRuleDomain domain : groupDomains) {
            if (desiredById.containsKey(domain.getPermissionColumnRuleId().value())) {
                continue;
            }
            if (domain.getPermissionColumnRuleBasicInfo() != null
                    && domain.getPermissionColumnRuleBasicInfo().excludedFieldNames().stream()
                    .anyMatch(hidden::contains)) {
                throw new MenuPermissionDeniedException();
            }
        }
    }

    /**
     * D21③ for a group save: no new hidden field may be introduced, omitted hidden fields are
     * backfilled, and a rule that carries hidden fields cannot be dropped wholesale.
     */
    private void applyGroupFieldUpperBound(String targetClass, Set<String> visible,
                                           Map<Long, PermissionColumnRuleBasicInfo> desiredById,
                                           List<PermissionColumnRuleBasicInfo> desiredNew,
                                           List<PermissionColumnRuleEntity> groupRows) {
        Set<String> hidden = hiddenFields(targetClass, visible);
        if (hidden.isEmpty()) {
            return;
        }
        for (PermissionColumnRuleBasicInfo info : desiredNew) {
            if (info.excludedFieldNames().stream().anyMatch(hidden::contains)) {
                throw new MenuPermissionDeniedException();
            }
        }
        Map<Long, PermissionColumnRuleEntity> storedById = new HashMap<>();
        groupRows.forEach(row -> storedById.put(row.getId(), row));
        for (Map.Entry<Long, PermissionColumnRuleBasicInfo> entry : desiredById.entrySet()) {
            PermissionColumnRuleEntity storedRow = storedById.get(entry.getKey());
            List<String> storedHidden = storedRow == null ? List.of()
                    : readExcluded(storedRow.getExcludedFields()).stream().filter(hidden::contains).toList();
            PermissionColumnRuleBasicInfo desired = entry.getValue();
            List<String> submittedHidden = desired.excludedFieldNames().stream().filter(hidden::contains).toList();
            if (!storedHidden.containsAll(submittedHidden)) {
                throw new MenuPermissionDeniedException();
            }
            LinkedHashSet<String> merged = new LinkedHashSet<>(desired.excludedFieldNames());
            merged.addAll(storedHidden);
            if (merged.size() != desired.excludedFieldNames().size()) {
                entry.setValue(new PermissionColumnRuleBasicInfo(desired.coordinate(), desired.roleIds(),
                        desired.deptIds(), desired.deptTreeIds(), desired.postIds(), desired.userIds(),
                        desired.coordinate().excludedFields(new ArrayList<>(merged))));
            }
        }
        for (PermissionColumnRuleEntity row : groupRows) {
            if (desiredById.containsKey(row.getId())) {
                continue;
            }
            if (readExcluded(row.getExcludedFields()).stream().anyMatch(hidden::contains)) {
                throw new MenuPermissionDeniedException();
            }
        }
    }

    private List<String> readExcluded(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return objectMapper.readValue(json, STRING_LIST);
        } catch (JsonProcessingException ex) {
            throw new RuntimeException("Failed to read permission column excluded fields", ex);
        }
    }

    public Mono<Void> cascadeRemoveRoleIds(List<Long> roleIds) {
        return cascadeRemoveSubjects(roleIds, SubjectDimension.ROLE);
    }

    public Mono<Void> cascadeRemoveDeptIds(List<Long> deptIds) {
        return cascadeRemoveSubjects(deptIds, SubjectDimension.DEPT);
    }

    public Mono<Void> cascadeRemovePostIds(List<Long> postIds) {
        return cascadeRemoveSubjects(postIds, SubjectDimension.POST);
    }

    public Mono<Void> cascadeRemoveUserIds(List<Long> userIds) {
        return cascadeRemoveSubjects(userIds, SubjectDimension.USER);
    }

    public Mono<Void> cascadeWipeByMenuIds(List<Long> menuIds) {
        if (CollectionUtils.isEmpty(menuIds)) {
            return Mono.empty();
        }
        if (eventMode()) {
            if (writeLookupQuerySupport == null) {
                return Mono.error(new IllegalStateException("Write lookup support is unavailable"));
            }
            Set<Long> menuIdSet = new HashSet<>(menuIds);
            return inTransaction(() -> doCascadeWipeByMenuIdsEvent(menuIdSet))
                    .then(invalidateAfterCommit());
        }
        return permissionColumnRuleRepository.findByMenuIdIn(menuIds)
                .filter(fingerprint::hasCoordinate)
                .map(PermissionColumnRuleEntity::getId)
                .collectList()
                .flatMap(ids -> ids.isEmpty() ? Mono.empty() : wipePermissionColumnRuleDomainService.wipeByIds(ids))
                .then(invalidateGrantCaches());
    }

    private Mono<Void> doCascadeWipeByMenuIdsEvent(Set<Long> menuIdSet) {
        return writeLookupQuerySupport.columnRulesByMenus(menuIdSet)
                .flatMap(preDomains -> {
                    List<LockTarget> locks = new ArrayList<>();
                    for (Long menuId : menuIdSet) {
                        if (menuId != null) {
                            locks.add(LockTarget.query("PERMISSION_COLUMN", "MENU", menuId));
                        }
                    }
                    preDomains.forEach(domain -> addRuleLocks(locks, domain));
                    return lockOwnerGuard()
                            .then(lockOrdered(locks))
                            .then(writeLookupQuerySupport.columnRulesByMenus(menuIdSet))
                            .flatMap(domains -> {
                                List<Long> ids = domains.stream()
                                        .filter(domain -> domain.getMenuId() != null
                                                && menuIdSet.contains(domain.getMenuId()))
                                        .filter(domain -> domain.getPermissionColumnRuleBasicInfo() != null)
                                        .map(domain -> domain.getPermissionColumnRuleId().value())
                                        .filter(Objects::nonNull)
                                        .distinct()
                                        .toList();
                                return ids.isEmpty() ? Mono.empty()
                                        : wipePermissionColumnRuleDomainService.wipeByIds(ids);
                            });
                });
    }

    /**
     * Subject dimension: which column a cascade cleanup has to clear.
     */
    private enum SubjectDimension {
        ROLE, DEPT, POST, USER
    }

    private Mono<Void> cascadeRemoveSubjects(List<Long> subjectIds, SubjectDimension dimension) {
        if (CollectionUtils.isEmpty(subjectIds)) {
            return Mono.empty();
        }
        List<Long> distinctIds = subjectIds.stream().filter(Objects::nonNull).distinct().toList();
        if (distinctIds.isEmpty()) {
            return Mono.empty();
        }
        if (eventMode()) {
            if (writeLookupQuerySupport == null) {
                return Mono.error(new IllegalStateException("Write lookup support is unavailable"));
            }
            return DataSourceRoute.write(inTransaction(() -> doCascadeRemoveSubjectsEvent(distinctIds, dimension)))
                    .then(invalidateAfterCommit());
        }
        return legacyCascadeRemoveSubjects(subjectIds, dimension).then(invalidateGrantCaches());
    }

    private Mono<Void> doCascadeRemoveSubjectsEvent(List<Long> subjectIds, SubjectDimension dimension) {
        String lookupType = subjectLookupType(dimension);
        Set<Long> removedIds = new HashSet<>(subjectIds);
        return writeLookupQuerySupport.columnRulesBySubjects(lookupType, subjectIds)
                .flatMap(preDomains -> {
                    List<LockTarget> locks = new ArrayList<>();
                    for (Long id : subjectIds) {
                        locks.add(LockTarget.query("PERMISSION_COLUMN", lookupType, id));
                    }
                    preDomains.forEach(domain -> addRuleLocks(locks, domain));
                    return lockOwnerGuard()
                            .then(lockOrdered(locks))
                            .then(writeLookupQuerySupport.columnRulesBySubjects(lookupType, subjectIds))
                            .flatMap(domains -> applyCascadeRemoveEvent(removedIds, dimension, domains));
                });
    }

    private Mono<Void> applyCascadeRemoveEvent(Set<Long> removedIds, SubjectDimension dimension,
                                               List<PermissionColumnRuleDomain> domains) {
        List<Mono<?>> ops = new ArrayList<>();
        List<Long> wipeIds = new ArrayList<>();
        for (PermissionColumnRuleDomain domain : domains) {
            PermissionColumnRuleBasicInfo info = domain.getPermissionColumnRuleBasicInfo();
            if (info == null) {
                continue;
            }
            List<Long> roleIds = new ArrayList<>(info.roleIds());
            List<Long> deptIds = new ArrayList<>(info.deptIds());
            List<Long> deptTreeIds = new ArrayList<>(info.deptTreeIds());
            List<Long> postIds = new ArrayList<>(info.postIds());
            List<Long> userIds = new ArrayList<>(info.userIds());
            List<List<Long>> targets = switch (dimension) {
                case ROLE -> List.of(roleIds);
                case DEPT -> List.of(deptIds, deptTreeIds);
                case POST -> List.of(postIds);
                case USER -> List.of(userIds);
            };
            if (targets.stream().allMatch(list -> list.stream().noneMatch(removedIds::contains))) {
                continue;
            }
            targets.forEach(list -> list.removeIf(removedIds::contains));
            if (roleIds.isEmpty() && deptIds.isEmpty() && deptTreeIds.isEmpty()
                    && postIds.isEmpty() && userIds.isEmpty()) {
                // aggregate invariant: a rule without subjects must not survive
                wipeIds.add(domain.getPermissionColumnRuleId().value());
            } else {
                PermissionColumnRuleBasicInfo updatedInfo = new PermissionColumnRuleBasicInfo(info.coordinate(),
                        roleIds, deptIds, deptTreeIds, postIds, userIds, info.excludedFields());
                PermissionColumnRuleEventCommand eventCommand = toEventCommand(updatedInfo, domain.getMenuId());
                eventCommand.setEventAction(ActionDomainEvent.UPDATED);
                eventCommand.setEntityId(domain.getPermissionColumnRuleId().value());
                eventCommand.setId(domain.getPermissionColumnRuleId().value());
                CommandProcessor<PermissionColumnRuleDomain, PermissionColumnRuleEventCommand> processor =
                        CommandProcessorRegister.mappingCommandProcessor(eventCommand);
                List<DomainEvent> events = processor.process(domain, eventCommand);
                for (DomainEvent event : events) {
                    domain.apply(event);
                }
                ops.add(permissionColumnRuleDomainRepository.save(domain));
            }
        }
        if (!wipeIds.isEmpty()) {
            ops.add(wipePermissionColumnRuleDomainService.wipeByIds(wipeIds));
        }
        return Flux.concat(ops).then();
    }

    private Mono<Void> legacyCascadeRemoveSubjects(List<Long> subjectIds, SubjectDimension dimension) {
        Set<Long> removedIds = new HashSet<>(subjectIds);
        return permissionColumnRuleRepository.findAll()
                .filter(fingerprint::hasCoordinate)
                .map(PermissionColumnRuleEntity::getId)
                .collectList()
                .flatMapMany(Flux::fromIterable)
                .flatMap(id -> permissionColumnRuleDomainRepository.load(new PermissionColumnRuleId(id))
                        .switchIfEmpty(Mono.empty()))
                .collectList()
                .flatMap(domains -> {
                    List<Mono<?>> ops = new ArrayList<>();
                    List<Long> wipeIds = new ArrayList<>();
                    for (PermissionColumnRuleDomain domain : domains) {
                        PermissionColumnRuleBasicInfo info = domain.getPermissionColumnRuleBasicInfo();
                        if (info == null) {
                            continue;
                        }
                        List<Long> roleIds = new ArrayList<>(info.roleIds());
                        List<Long> deptIds = new ArrayList<>(info.deptIds());
                        List<Long> deptTreeIds = new ArrayList<>(info.deptTreeIds());
                        List<Long> postIds = new ArrayList<>(info.postIds());
                        List<Long> userIds = new ArrayList<>(info.userIds());
                        List<List<Long>> targets = switch (dimension) {
                            case ROLE -> List.of(roleIds);
                            case DEPT -> List.of(deptIds, deptTreeIds);
                            case POST -> List.of(postIds);
                            case USER -> List.of(userIds);
                        };
                        if (targets.stream().allMatch(list -> list.stream().noneMatch(removedIds::contains))) {
                            continue;
                        }
                        targets.forEach(list -> list.removeIf(removedIds::contains));
                        if (roleIds.isEmpty() && deptIds.isEmpty() && deptTreeIds.isEmpty()
                                && postIds.isEmpty() && userIds.isEmpty()) {
                            wipeIds.add(domain.getPermissionColumnRuleId().value());
                        } else {
                            PermissionColumnRuleBasicInfo updatedInfo = new PermissionColumnRuleBasicInfo(
                                    info.coordinate(), roleIds, deptIds, deptTreeIds, postIds, userIds,
                                    info.excludedFields());
                            domain.update(updatedInfo);
                            ops.add(permissionColumnRuleDomainRepository.save(domain));
                        }
                    }
                    if (!wipeIds.isEmpty()) {
                        ops.add(wipePermissionColumnRuleDomainService.wipeByIds(wipeIds));
                    }
                    return Flux.concat(ops).then();
                });
    }

    private static String subjectLookupType(SubjectDimension dimension) {
        return switch (dimension) {
            case ROLE -> "SUBJECT_ROLE";
            case DEPT -> "SUBJECT_DEPT";
            case POST -> "SUBJECT_POST";
            case USER -> "SUBJECT_USER";
        };
    }

    private Mono<Void> invalidateGrantCaches() {
        return reactiveRedisCacheHelper.deleteCache("col:scope:*").onErrorResume(e -> Mono.empty())
                .then(reactiveRedisCacheHelper.deleteCache("user:*:menuWithPermissions").onErrorResume(e -> Mono.empty()))
                .then(reactiveRedisCacheHelper.deleteCache("user:*:menuWithoutPermissions").onErrorResume(e -> Mono.empty()))
                .then(reactiveRedisCacheHelper.deleteCache("auth:user:detail:*").onErrorResume(e -> Mono.empty()));
    }

    private PermissionColumnRuleBasicInfo toBasicInfo(String targetClass, String action, List<Long> roleIds,
                                                      List<Long> deptIds, List<Long> deptTreeIds, List<Long> postIds,
                                                      List<Long> userIds, List<String> excludedFields) {
        return PermissionColumnRuleBasicInfo.of(targetClass, action, roleIds, deptIds, deptTreeIds, postIds,
                userIds, excludedFields);
    }

    private PermissionColumnRuleBasicInfo toBasicInfo(ColumnRuleCoordinate coordinate,
                                                      SaveMenuRulesCommand.RuleItem rule) {
        return new PermissionColumnRuleBasicInfo(coordinate, rule.getRoleIds(), rule.getDeptIds(),
                rule.getDeptTreeIds(), rule.getPostIds(), rule.getUserIds(),
                coordinate.excludedFields(rule.getExcludedFields()));
    }

    private void validateAgainstBaseline(ColumnRuleCoordinate coordinate,
                                        List<PermissionColumnRuleBasicInfo> desiredList) {
        coordinate.requireKnownIn(scanBaseline.knownClassNames());
        ScannedClass scanned = scanBaseline.scanned(coordinate.targetClass())
                .orElseThrow(() -> new PermissionColumnTargetClassInvalidException(coordinate.targetClass()));
        Set<String> neverExcludable = new LinkedHashSet<>(scanned.structFields());
        neverExcludable.addAll(scanned.requiredFields());
        for (PermissionColumnRuleBasicInfo basicInfo : desiredList) {
            basicInfo.excludedFields().requireBelongTo(scanned.fieldNamesAsSet());
            Set<String> offended = new LinkedHashSet<>(basicInfo.excludedFieldNames());
            offended.retainAll(neverExcludable);
            if (!offended.isEmpty()) {
                throw new PermissionColumnRequiredFieldMissingException(coordinate.targetClass(), offended);
            }
        }
    }

    private Set<String> takenKeys(List<PermissionColumnRuleEntity> rows, ColumnRuleAction action, Set<Long> exceptIds) {
        Set<String> taken = new LinkedHashSet<>();
        for (PermissionColumnRuleEntity row : rows) {
            if (exceptIds.contains(row.getId()) || !action.name().equals(trimmed(row.getAction()))) {
                continue;
            }
            taken.add(fingerprint.of(row));
        }
        return taken;
    }

    private void requireSubjectKeyFree(Set<String> taken, List<PermissionColumnRuleBasicInfo> desiredList) {
        Set<String> keys = new HashSet<>(taken);
        for (PermissionColumnRuleBasicInfo basicInfo : desiredList) {
            if (!keys.add(basicInfo.subjectKey())) {
                throw new PermissionColumnRuleDuplicateException();
            }
        }
    }

    private static String trimmed(String raw) {
        return raw == null ? "" : raw.trim();
    }

    private Mono<Void> replaceGroupEvent(Long menuId,
                                         Map<Long, PermissionColumnRuleBasicInfo> desiredById,
                                         List<PermissionColumnRuleBasicInfo> desiredNew,
                                         List<PermissionColumnRuleDomain> existing) {
        Map<Long, PermissionColumnRuleDomain> existingById = new HashMap<>();
        for (PermissionColumnRuleDomain domain : existing) {
            existingById.put(domain.getPermissionColumnRuleId().value(), domain);
        }
        List<Mono<?>> ops = new ArrayList<>();
        for (PermissionColumnRuleBasicInfo basicInfo : desiredNew) {
            PermissionColumnRuleDomain domain = permissionColumnRuleDomainFactory.newInstance(basicInfo);
            PermissionColumnRuleEventCommand eventCommand = toEventCommand(basicInfo, menuId);
            eventCommand.setEventAction(ActionDomainEvent.CREATED);
            CommandProcessor<PermissionColumnRuleDomain, PermissionColumnRuleEventCommand> processor =
                    CommandProcessorRegister.mappingCommandProcessor(eventCommand);
            List<DomainEvent> events = processor.process(domain, eventCommand);
            for (DomainEvent event : events) {
                domain.apply(event);
            }
            ops.add(permissionColumnRuleDomainRepository.save(domain));
        }
        for (Map.Entry<Long, PermissionColumnRuleBasicInfo> entry : desiredById.entrySet()) {
            PermissionColumnRuleDomain current = existingById.get(entry.getKey());
            if (current == null) {
                return Mono.error(new PermissionColumnNotFoundException());
            }
            if (!entry.getValue().equals(current.getPermissionColumnRuleBasicInfo())) {
                Long ruleMenuId = current.getMenuId() != null ? current.getMenuId() : menuId;
                PermissionColumnRuleEventCommand eventCommand = toEventCommand(entry.getValue(), ruleMenuId);
                eventCommand.setEventAction(ActionDomainEvent.UPDATED);
                eventCommand.setEntityId(current.getPermissionColumnRuleId().value());
                eventCommand.setId(current.getPermissionColumnRuleId().value());
                CommandProcessor<PermissionColumnRuleDomain, PermissionColumnRuleEventCommand> processor =
                        CommandProcessorRegister.mappingCommandProcessor(eventCommand);
                List<DomainEvent> events = processor.process(current, eventCommand);
                for (DomainEvent event : events) {
                    current.apply(event);
                }
                ops.add(permissionColumnRuleDomainRepository.save(current));
            }
        }
        List<Long> revokedIds = existing.stream()
                .map(domain -> domain.getPermissionColumnRuleId().value())
                .filter(id -> !desiredById.containsKey(id))
                .toList();
        if (!revokedIds.isEmpty()) {
            ops.add(wipePermissionColumnRuleDomainService.wipeByIds(revokedIds));
        }
        return Flux.concat(ops).then();
    }

    private Mono<Void> replaceGroup(Map<Long, PermissionColumnRuleBasicInfo> desiredById,
                                    List<PermissionColumnRuleBasicInfo> desiredNew,
                                    List<PermissionColumnRuleDomain> existing) {
        Map<Long, PermissionColumnRuleDomain> existingById = new HashMap<>();
        for (PermissionColumnRuleDomain domain : existing) {
            existingById.put(domain.getPermissionColumnRuleId().value(), domain);
        }
        List<Mono<?>> ops = new ArrayList<>();

        for (PermissionColumnRuleBasicInfo basicInfo : desiredNew) {
            PermissionColumnRuleDomain domain = permissionColumnRuleDomainFactory.newInstance(basicInfo);
            domain.create();
            ops.add(permissionColumnRuleDomainRepository.save(domain));
        }

        for (Map.Entry<Long, PermissionColumnRuleBasicInfo> entry : desiredById.entrySet()) {
            PermissionColumnRuleDomain current = existingById.get(entry.getKey());
            if (current == null) {
                return Mono.error(new PermissionColumnNotFoundException());
            }
            if (!entry.getValue().equals(current.getPermissionColumnRuleBasicInfo())) {
                current.update(entry.getValue());
                ops.add(permissionColumnRuleDomainRepository.save(current));
            }
        }

        List<Long> revokedIds = existing.stream()
                .map(domain -> domain.getPermissionColumnRuleId().value())
                .filter(id -> !desiredById.containsKey(id))
                .toList();
        if (!revokedIds.isEmpty()) {
            ops.add(wipePermissionColumnRuleDomainService.wipeByIds(revokedIds));
        }
        return Flux.concat(ops).then();
    }

    private Mono<Void> lockRuleIds(List<Long> ids) {
        List<Long> distinctIds = ids.stream().filter(Objects::nonNull).distinct().toList();
        return Flux.fromIterable(distinctIds)
                .concatMap(id -> permissionColumnRuleDomainRepository.load(new PermissionColumnRuleId(id)))
                .collectList()
                .flatMap(domains -> {
                    List<LockTarget> locks = new ArrayList<>();
                    distinctIds.forEach(id -> locks.add(LockTarget.marker("PERMISSION_COLUMN", id)));
                    domains.forEach(domain -> addRuleLocks(locks, domain));
                    return lockOwnerGuard().then(lockOrdered(locks));
                });
    }

    public Mono<Void> delete(List<Long> ids) {
        if (CollectionUtils.isEmpty(ids)) {
            return Mono.empty();
        }
        if (!eventMode()) {
            return deletePermissionColumnRuleDomainService.deleteByIds(ids);
        }
        return inTransaction(() -> lockRuleIds(ids)
                .then(deletePermissionColumnRuleDomainService.deleteByIds(ids)))
                .then(invalidateAfterCommit());
    }

    public Mono<Void> restore(List<Long> ids) {
        if (CollectionUtils.isEmpty(ids)) {
            return Mono.empty();
        }
        if (!eventMode()) {
            return restorePermissionColumnRuleDomainService.restoreByIds(ids);
        }
        return inTransaction(() -> lockRuleIds(ids)
                .then(restorePermissionColumnRuleDomainService.restoreByIds(ids)))
                .then(invalidateAfterCommit());
    }

    public Mono<Void> wipe(List<Long> ids) {
        if (CollectionUtils.isEmpty(ids)) {
            return Mono.empty();
        }
        if (!eventMode()) {
            return wipePermissionColumnRuleDomainService.wipeByIds(ids);
        }
        return inTransaction(() -> lockRuleIds(ids)
                .then(wipePermissionColumnRuleDomainService.wipeByIds(ids)))
                .then(invalidateAfterCommit());
    }
}
