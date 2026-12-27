package com.ddd4j.application.service.permissionRow;

import com.ddd4j.application.service.common.WriteLookupQuerySupport;
import com.ddd4j.domain.CommandProcessor;
import com.ddd4j.domain.CommandProcessorRegister;
import com.ddd4j.domain.DomainEvent;
import com.ddd4j.domain.permissionRow.commands.PermissionRowEventCommand;
import com.ddd4j.application.service.permissionColumn.ScannedClass;
import com.ddd4j.application.service.permissionColumn.ScanBaseline;
import com.ddd4j.application.service.permissionRow.dto.PermissionRowCommand;
import com.ddd4j.application.service.permissionRow.dto.SaveRoleGrantsCommand;
import com.ddd4j.application.service.role.OwnerRoleChecker;
import com.ddd4j.domain.auth.ReactiveSecurityUtils;
import com.ddd4j.domain.event.ActionDomainEvent;
import com.ddd4j.domain.permissionRow.DeletePermissionRowDomainService;
import com.ddd4j.domain.permissionRow.PermissionRowBasicInfo;
import com.ddd4j.domain.permissionRow.PermissionRowDomain;
import com.ddd4j.domain.permissionRow.PermissionRowDomainFactory;
import com.ddd4j.domain.permissionRow.PermissionRowDomainRepository;
import com.ddd4j.domain.permissionRow.PermissionRowId;
import com.ddd4j.domain.permissionRow.PermissionScopeDomain;
import com.ddd4j.domain.permissionRow.PermissionScopeDomainRepository;
import com.ddd4j.domain.permissionRow.PermissionScopeId;
import com.ddd4j.domain.permissionRow.RestorePermissionRowDomainService;
import com.ddd4j.domain.permissionRow.WipePermissionRowDomainService;
import com.ddd4j.domain.permissionRow.commands.PermissionScopeEventCommand;
import com.ddd4j.domain.menu.MenuId;
import com.ddd4j.domain.menu.SysMenuDomain;
import com.ddd4j.domain.menu.SysMenuDomainRepository;
import com.ddd4j.domain.role.RoleId;
import com.ddd4j.domain.role.SysRoleDomain;
import com.ddd4j.domain.role.SysRoleDomainRepository;
import com.ddd4j.domain.permissionRow.exception.PermissionRowMenuDuplicateException;
import com.ddd4j.domain.permissionRow.exception.PermissionRowNotFoundException;
import com.ddd4j.domain.permissionRow.exception.PermissionRowRoleIdNullException;
import com.ddd4j.domain.permissionRow.exception.PermissionRowScopeDuplicateException;
import com.ddd4j.domain.permissionRow.exception.PermissionRowScopeNotAllowedException;
import com.ddd4j.domain.permissionRow.exception.PermissionRowVersionConflictException;
import com.ddd4j.domain.permissionRow.exception.PermissionScopeTargetClassInvalidException;
import com.ddd4j.domain.permissionRow.exception.PermissionRowMenuIdNullException;
import com.ddd4j.infrastructure.cache.util.ReactiveRedisCacheHelper;
import com.ddd4j.infrastructure.persistence.EventSourcedAggregateStore;
import com.ddd4j.infrastructure.persistence.entity.PermissionRowEntity;
import com.ddd4j.infrastructure.persistence.entity.PermissionScopeEntity;
import com.ddd4j.infrastructure.persistence.entity.SysMenuEntity;
import com.ddd4j.infrastructure.persistence.r2dbc.PermissionRowRepository;
import com.ddd4j.infrastructure.persistence.r2dbc.PermissionScopeRepository;
import com.ddd4j.infrastructure.persistence.r2dbc.SysMenuRepository;
import com.ddd4j.infrastructure.persistence.r2dbc.SysRoleRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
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
import java.util.HashMap;
import java.util.HashSet;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class PermissionRowApplicationService {

    private static final int MENU_TYPE_MENU = 2;

    private final PermissionRowDomainRepository permissionRowDomainRepository;

    private final PermissionRowDomainFactory permissionRowDomainFactory;

    private final DeletePermissionRowDomainService deletePermissionRowDomainService;

    private final RestorePermissionRowDomainService restorePermissionRowDomainService;

    private final WipePermissionRowDomainService wipePermissionRowDomainService;

    private final PermissionRowRepository permissionRowRepository;

    private final PermissionScopeRepository permissionScopeRepository;

    private final SysMenuRepository sysMenuRepository;

    private final SysRoleRepository sysRoleRepository;

    private final ReactiveRedisCacheHelper reactiveRedisCacheHelper;

    private final OwnerRoleChecker ownerRoleChecker;

    private final ScanBaseline scanBaseline;

    private final ObjectMapper objectMapper;

    @Autowired(required = false)
    private PermissionScopeDomainRepository permissionScopeDomainRepository;

    @Autowired(required = false)
    private EventSourcedAggregateStore eventSourcedAggregateStore;

    @Autowired(required = false)
    private SysRoleDomainRepository sysRoleDomainRepository;

    @Autowired(required = false)
    private SysMenuDomainRepository sysMenuDomainRepository;

    @Autowired(required = false)
    private WriteLookupQuerySupport writeLookupQuerySupport;

    @Autowired(required = false)
    private ReactiveTransactionManager transactionManager;

    private boolean eventMode() {
        return eventSourcedAggregateStore != null;
    }

    private <T> Mono<T> inTransaction(java.util.function.Supplier<Mono<T>> supplier) {
        if (transactionManager == null) {
            return supplier.get();
        }
        return TransactionalOperator.create(transactionManager).transactional(Mono.defer(supplier));
    }

    private Mono<Void> requireOwner() {
        return ReactiveSecurityUtils.getCurrentUserId()
                .flatMap(ownerRoleChecker::hasOwnerRole)
                .flatMap(isOwner -> Boolean.TRUE.equals(isOwner)
                        ? Mono.<Void>empty()
                        : Mono.error(new AccessDeniedException("Only owner roles can grant row permissions")));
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

    private Mono<Void> requireActiveRole(Long roleId) {
        if (writeLookupQuerySupport == null) {
            return Mono.error(new IllegalStateException("Write lookup support is unavailable"));
        }
        return writeLookupQuerySupport.loadRole(roleId)
                .switchIfEmpty(Mono.error(new PermissionRowNotFoundException()))
                .flatMap(role -> role.getRoleBasicInfo() == null || Boolean.TRUE.equals(role.getDeleteStatus())
                        ? Mono.error(new PermissionRowNotFoundException())
                        : Mono.empty());
    }

    private Mono<Void> requireActiveMenus(Collection<Long> menuIds) {
        if (writeLookupQuerySupport == null) {
            return Mono.error(new IllegalStateException("Write lookup support is unavailable"));
        }
        if (menuIds == null || menuIds.isEmpty()) {
            return Mono.empty();
        }
        if (menuIds.stream().anyMatch(Objects::isNull)) {
            return Mono.error(new PermissionRowMenuIdNullException());
        }
        List<Long> requested = menuIds.stream().distinct().toList();
        return writeLookupQuerySupport.menusByIds(requested)
                .flatMap(menus -> {
                    Map<Long, SysMenuDomain> byId = new HashMap<>();
                    for (SysMenuDomain menu : menus) {
                        if (menu != null && menu.getMenuId() != null && menu.getMenuId().value() != null) {
                            byId.put(menu.getMenuId().value(), menu);
                        }
                    }
                    for (Long menuId : requested) {
                        SysMenuDomain menu = byId.get(menuId);
                        if (menu == null || Boolean.TRUE.equals(menu.getDeleteStatus())) {
                            return Mono.error(new PermissionRowNotFoundException());
                        }
                    }
                    return Mono.empty();
                });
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

    public Mono<Long> create(PermissionRowCommand command) {
        PermissionRowBasicInfo permissionRowBasicInfo = new PermissionRowBasicInfo(command.getRoleId(), command.getMenuId(), command.getDeptIds(), command.getDeptTreeIds(), command.getPostIds(), command.getUserIds());
        PermissionRowDomain domain = permissionRowDomainFactory.newInstance(permissionRowBasicInfo);
        if (!eventMode()) {
            domain.create();
            return permissionRowDomainRepository.save(domain);
        }
        PermissionRowEventCommand eventCommand = toEventCommand(permissionRowBasicInfo);
        eventCommand.setEventAction(ActionDomainEvent.CREATED);
        CommandProcessor<PermissionRowDomain, PermissionRowEventCommand> processor =
                CommandProcessorRegister.mappingCommandProcessor(eventCommand);
        List<DomainEvent> events = processor.process(domain, eventCommand);
        for (DomainEvent event : events) {
            domain.apply(event);
        }
        Long newId = domain.getPermissionRowId() == null ? null : domain.getPermissionRowId().value();
        List<LockTarget> locks = new ArrayList<>();
        locks.add(LockTarget.query("PERMISSION_ROW", "ROLE", permissionRowBasicInfo.roleId()));
        locks.add(LockTarget.query("PERMISSION_ROW", "MENU", permissionRowBasicInfo.menuId()));
        if (newId != null) {
            locks.add(LockTarget.marker("PERMISSION_ROW", newId));
        }
        return inTransaction(() -> requireActiveRole(permissionRowBasicInfo.roleId())
                .then(requireActiveMenus(List.of(permissionRowBasicInfo.menuId())))
                .then(lockOrdered(locks))
                .then(permissionRowDomainRepository.save(domain)))
                .flatMap(id -> invalidateAfterCommit().thenReturn(id));
    }

    public Mono<Void> update(PermissionRowCommand command) {
        PermissionRowBasicInfo permissionRowBasicInfo = new PermissionRowBasicInfo(command.getRoleId(), command.getMenuId(), command.getDeptIds(), command.getDeptTreeIds(), command.getPostIds(), command.getUserIds());
        if (!eventMode()) {
            return permissionRowDomainRepository.load(new PermissionRowId(command.getId()))
                    .switchIfEmpty(Mono.error(new PermissionRowNotFoundException()))
                    .flatMap(domain -> {
                        domain.update(permissionRowBasicInfo);
                        return permissionRowDomainRepository.save(domain);
                    }).then();
        }
        return inTransaction(() -> permissionRowDomainRepository.load(new PermissionRowId(command.getId()))
                .switchIfEmpty(Mono.error(new PermissionRowNotFoundException()))
                .flatMap(preDomain -> {
                    PermissionRowBasicInfo oldInfo = preDomain.getPermissionRowBasicInfo();
                    List<LockTarget> locks = new ArrayList<>();
                    locks.add(LockTarget.marker("PERMISSION_ROW", command.getId()));
                    locks.add(LockTarget.query("PERMISSION_ROW", "ROLE", permissionRowBasicInfo.roleId()));
                    locks.add(LockTarget.query("PERMISSION_ROW", "MENU", permissionRowBasicInfo.menuId()));
                    if (oldInfo != null) {
                        if (oldInfo.roleId() != null) {
                            locks.add(LockTarget.query("PERMISSION_ROW", "ROLE", oldInfo.roleId()));
                        }
                        if (oldInfo.menuId() != null) {
                            locks.add(LockTarget.query("PERMISSION_ROW", "MENU", oldInfo.menuId()));
                        }
                    }
                    return requireActiveRole(permissionRowBasicInfo.roleId())
                            .then(requireActiveMenus(List.of(permissionRowBasicInfo.menuId())))
                            .then(lockOrdered(locks))
                            .then(permissionRowDomainRepository.load(new PermissionRowId(command.getId()))
                                    .switchIfEmpty(Mono.error(new PermissionRowNotFoundException()))
                                    .flatMap(domain -> {
                                        if (Boolean.TRUE.equals(domain.getDeleteStatus())) {
                                            return Mono.error(new PermissionRowNotFoundException());
                                        }
                                        PermissionRowEventCommand eventCommand = toEventCommand(permissionRowBasicInfo);
                                        eventCommand.setEventAction(ActionDomainEvent.UPDATED);
                                        eventCommand.setEntityId(command.getId());
                                        eventCommand.setId(command.getId());
                                        CommandProcessor<PermissionRowDomain, PermissionRowEventCommand> processor =
                                                CommandProcessorRegister.mappingCommandProcessor(eventCommand);
                                        List<DomainEvent> events = processor.process(domain, eventCommand);
                                        for (DomainEvent event : events) {
                                            domain.apply(event);
                                        }
                                        return permissionRowDomainRepository.save(domain);
                                    }));
                })).then(invalidateAfterCommit());
    }

    private PermissionRowEventCommand toEventCommand(PermissionRowBasicInfo info) {
        PermissionRowEventCommand command = new PermissionRowEventCommand();
        command.setRoleId(info.roleId());
        command.setMenuId(info.menuId());
        command.setDeptIds(info.deptIds());
        command.setDeptTreeIds(info.deptTreeIds());
        command.setPostIds(info.postIds());
        command.setUserIds(info.userIds());
        return command;
    }

    public Mono<Void> saveByRole(SaveRoleGrantsCommand command) {
        if (command.getRoleId() == null) {
            return Mono.error(new PermissionRowRoleIdNullException());
        }
        return requireOwner().then(doSaveByRole(command));
    }

    private Mono<Void> doSaveByRole(SaveRoleGrantsCommand command) {
        List<SaveRoleGrantsCommand.GrantItem> grants = command.getGrants() == null ? List.of() : command.getGrants();

        Set<Long> seen = new HashSet<>();
        for (SaveRoleGrantsCommand.GrantItem grant : grants) {
            if (!seen.add(grant.getMenuId())) {
                return Mono.error(new PermissionRowMenuDuplicateException());
            }
        }

        Map<String, SaveRoleGrantsCommand.ScopeItem> desiredScopes = new LinkedHashMap<>();
        for (SaveRoleGrantsCommand.ScopeItem scope : command.getScopes() == null
                ? List.<SaveRoleGrantsCommand.ScopeItem>of() : command.getScopes()) {
            String targetClass = scope.getTargetClass() == null ? "" : scope.getTargetClass().trim();
            ScannedClass scanned = targetClass.isEmpty() ? null : scanBaseline.scanned(targetClass).orElse(null);
            if (scanned == null || scanned.source() != ScannedClass.Source.VIEW) {
                return Mono.error(new PermissionScopeTargetClassInvalidException(targetClass));
            }
            if (desiredScopes.put(targetClass, scope) != null
                    || hasDuplicateId(scope.getDeptIds()) || hasDuplicateId(scope.getDeptTreeIds())
                    || hasDuplicateId(scope.getPostIds()) || hasDuplicateId(scope.getUserIds())
                    || hasDuplicateId(scope.getRoleIds())) {
                return Mono.error(new PermissionRowScopeDuplicateException());
            }
        }

        List<Long> menuIds = grants.stream().map(SaveRoleGrantsCommand.GrantItem::getMenuId).toList();

        if (eventMode()) {
            return doSaveByRoleEvent(command, grants, desiredScopes).then(invalidateAfterCommit());
        }
        return sysRoleRepository.lockByIdForUpdate(command.getRoleId())
                .thenMany(sysMenuRepository.findByIdInAndDeleteStatus(menuIds, false).collectList().flatMapMany(Flux::fromIterable))
                .collectMap(SysMenuEntity::getId, SysMenuEntity::getMenuType)
                .flatMap(typeMap -> {
                    Map<Long, PermissionRowBasicInfo> desired = buildDesired(command, grants, typeMap);
                    return Mono.zip(
                                    permissionRowRepository
                                            .findByRoleIdAndDeleteStatus(command.getRoleId(), false).collectList(),
                                    permissionScopeRepository
                                            .findByRoleIdInAndDeleteStatus(List.of(command.getRoleId()), false)
                                            .collectList())
                            .flatMap(tuple -> {
                                if (!GrantVersionStamp.of(tuple.getT1(), tuple.getT2()).equals(command.getVersion())) {
                                    return Mono.<Void>error(new PermissionRowVersionConflictException());
                                }
                                return Flux.fromIterable(tuple.getT1())
                                        .flatMap(e -> permissionRowDomainRepository.load(new PermissionRowId(e.getId())))
                                        .collectList()
                                        .flatMap(existing -> {
                                            List<Mono<?>> ops = new ArrayList<>();
                                            ops.addAll(replaceGrantsLegacy(command.getRoleId(), desired, existing));
                                            ops.addAll(replaceScopesLegacy(command.getRoleId(), desiredScopes, tuple.getT2()));
                                            return Flux.concat(ops).then();
                                        });
                            });
                })
                .then(invalidateGrantCaches());
    }

    private Map<Long, PermissionRowBasicInfo> buildDesired(SaveRoleGrantsCommand command,
                                                           List<SaveRoleGrantsCommand.GrantItem> grants,
                                                           Map<Long, Integer> typeMap) {
        Map<Long, PermissionRowBasicInfo> desired = new HashMap<>();
        for (SaveRoleGrantsCommand.GrantItem grant : grants) {
            PermissionRowBasicInfo basicInfo = new PermissionRowBasicInfo(
                    command.getRoleId(), grant.getMenuId(),
                    grant.getDeptIds(), grant.getDeptTreeIds(), grant.getPostIds(), grant.getUserIds());
            Integer menuType = typeMap == null ? null : typeMap.get(grant.getMenuId());
            if (menuType != null && menuType != MENU_TYPE_MENU && !basicInfo.isScopeEmpty()) {
                throw new PermissionRowScopeNotAllowedException();
            }
            desired.put(grant.getMenuId(), basicInfo);
        }
        return desired;
    }

    private Mono<Void> doSaveByRoleEvent(SaveRoleGrantsCommand command,
                                         List<SaveRoleGrantsCommand.GrantItem> grants,
                                         Map<String, SaveRoleGrantsCommand.ScopeItem> desiredScopes) {
        if (sysRoleDomainRepository == null || sysMenuDomainRepository == null
                || permissionScopeDomainRepository == null || writeLookupQuerySupport == null) {
            return Mono.error(new IllegalStateException("Permission row event repositories are unavailable"));
        }
        List<Long> menuIds = grants.stream().map(SaveRoleGrantsCommand.GrantItem::getMenuId)
                .filter(Objects::nonNull).distinct().toList();
        return inTransaction(() -> writeLookupQuerySupport.lockOwnerGuard()
                .then(requireOwner())
                .then(writeLookupQuerySupport.permissionRowsByRole(command.getRoleId()))
                .flatMap(preRows -> writeLookupQuerySupport.permissionScopesByRole(command.getRoleId())
                        .flatMap(preScopes -> {
                            List<LockTarget> locks = new ArrayList<>();
                            locks.add(LockTarget.query("PERMISSION_ROW", "ROLE", command.getRoleId()));
                            locks.add(LockTarget.query("PERMISSION_SCOPE", "ROLE", command.getRoleId()));
                            Set<Long> menuLockIds = new LinkedHashSet<>(menuIds);
                            for (PermissionRowDomain row : preRows) {
                                if (row.getPermissionRowBasicInfo() != null) {
                                    if (row.getPermissionRowBasicInfo().menuId() != null) {
                                        menuLockIds.add(row.getPermissionRowBasicInfo().menuId());
                                    }
                                    if (row.getPermissionRowId() != null
                                            && row.getPermissionRowId().value() != null) {
                                        locks.add(LockTarget.marker("PERMISSION_ROW",
                                                row.getPermissionRowId().value()));
                                    }
                                }
                            }
                            for (PermissionScopeDomain scope : preScopes) {
                                if (scope.getPermissionScopeId() != null
                                        && scope.getPermissionScopeId().value() != null) {
                                    locks.add(LockTarget.marker("PERMISSION_SCOPE",
                                            scope.getPermissionScopeId().value()));
                                }
                            }
                            for (Long menuId : menuLockIds) {
                                locks.add(LockTarget.query("PERMISSION_ROW", "MENU", menuId));
                            }
                            return lockOrdered(locks)
                                    .then(requireActiveRole(command.getRoleId()))
                                    .then(requireActiveMenus(menuIds))
                                    .then(writeLookupQuerySupport.loadRole(command.getRoleId())
                                            .switchIfEmpty(Mono.error(new PermissionRowNotFoundException())))
                                    .flatMap(role -> writeLookupQuerySupport.menusByIds(menuIds)
                                            .flatMap(menuDomains -> writeLookupQuerySupport
                                                    .permissionRowsByRole(command.getRoleId())
                                                    .flatMap(rowDomains -> writeLookupQuerySupport
                                                            .permissionScopesByRole(command.getRoleId())
                                                            .flatMap(scopeDomains -> applyRoleGrantsEvent(
                                                                    command, grants, desiredScopes,
                                                                    menuDomains, rowDomains, scopeDomains)))));
                        })));
    }

    private Mono<Void> applyRoleGrantsEvent(SaveRoleGrantsCommand command,
                                            List<SaveRoleGrantsCommand.GrantItem> grants,
                                            Map<String, SaveRoleGrantsCommand.ScopeItem> desiredScopes,
                                            List<SysMenuDomain> menuDomains,
                                            List<PermissionRowDomain> rowDomains,
                                            List<PermissionScopeDomain> scopeDomains) {
        Map<Long, Integer> typeMap = new HashMap<>();
        for (SysMenuDomain menu : menuDomains) {
            if (Boolean.TRUE.equals(menu.getDeleteStatus())
                    || menu.getMenuId() == null
                    || menu.getMenuId().value() == null) {
                continue;
            }
            Integer menuType = menu.getMenuExtendInfo() == null
                    ? null : menu.getMenuExtendInfo().menuType();
            typeMap.put(menu.getMenuId().value(), menuType);
        }
        Map<Long, PermissionRowBasicInfo> desired;
        try {
            desired = buildDesired(command, grants, typeMap);
        } catch (RuntimeException ex) {
            return Mono.error(ex);
        }
        List<PermissionRowDomain> activeRows = rowDomains.stream()
                .filter(domain -> !Boolean.TRUE.equals(domain.getDeleteStatus()))
                .filter(domain -> domain.getPermissionRowBasicInfo() != null
                        && Objects.equals(command.getRoleId(), domain.getPermissionRowBasicInfo().roleId()))
                .toList();
        List<PermissionScopeDomain> activeScopes = scopeDomains.stream()
                .filter(domain -> !Boolean.TRUE.equals(domain.getDeleteStatus()))
                .filter(domain -> Objects.equals(command.getRoleId(), domain.getRoleId()))
                .toList();
        if (!GrantVersionStamp.ofDomains(activeRows, activeScopes).equals(command.getVersion())) {
            return Mono.error(new PermissionRowVersionConflictException());
        }
        List<Mono<?>> ops = new ArrayList<>();
        ops.addAll(replaceGrantsEvent(desired, activeRows));
        ops.addAll(replaceScopesEvent(command.getRoleId(), desiredScopes, activeScopes));
        return Flux.concat(ops).then();
    }

    private List<Mono<?>> replaceGrantsEvent(Map<Long, PermissionRowBasicInfo> desired,
                                             List<PermissionRowDomain> existing) {
        Map<Long, PermissionRowDomain> existingByMenu = new HashMap<>();
        for (PermissionRowDomain domain : existing) {
            existingByMenu.put(domain.getPermissionRowBasicInfo().menuId(), domain);
        }
        List<Mono<?>> ops = new ArrayList<>();
        for (Map.Entry<Long, PermissionRowBasicInfo> entry : desired.entrySet()) {
            if (existingByMenu.containsKey(entry.getKey())) {
                continue;
            }
            PermissionRowDomain domain = permissionRowDomainFactory.newInstance(entry.getValue());
            PermissionRowEventCommand eventCommand = toEventCommand(entry.getValue());
            eventCommand.setEventAction(ActionDomainEvent.CREATED);
            CommandProcessor<PermissionRowDomain, PermissionRowEventCommand> processor =
                    CommandProcessorRegister.mappingCommandProcessor(eventCommand);
            List<DomainEvent> events = processor.process(domain, eventCommand);
            for (DomainEvent event : events) {
                domain.apply(event);
            }
            ops.add(permissionRowDomainRepository.save(domain));
        }
        List<Long> revokedIds = existing.stream()
                .filter(d -> !desired.containsKey(d.getPermissionRowBasicInfo().menuId()))
                .map(d -> d.getPermissionRowId().value())
                .toList();
        if (!revokedIds.isEmpty()) {
            ops.add(wipePermissionRowDomainService.wipeByIds(revokedIds));
        }
        return ops;
    }

    private List<Mono<?>> replaceGrantsLegacy(Long roleId, Map<Long, PermissionRowBasicInfo> desired,
                                              List<PermissionRowDomain> existing) {
        Map<Long, PermissionRowDomain> existingByMenu = new HashMap<>();
        for (PermissionRowDomain domain : existing) {
            existingByMenu.put(domain.getPermissionRowBasicInfo().menuId(), domain);
        }
        List<Mono<?>> ops = new ArrayList<>();
        for (Map.Entry<Long, PermissionRowBasicInfo> entry : desired.entrySet()) {
            if (existingByMenu.containsKey(entry.getKey())) {
                continue;
            }
            PermissionRowDomain domain = permissionRowDomainFactory.newInstance(entry.getValue());
            domain.create();
            ops.add(permissionRowDomainRepository.save(domain));
        }
        List<Long> revokedIds = existing.stream()
                .filter(d -> !desired.containsKey(d.getPermissionRowBasicInfo().menuId()))
                .map(d -> d.getPermissionRowId().value())
                .toList();
        if (!revokedIds.isEmpty()) {
            ops.add(wipePermissionRowDomainService.wipeByIds(revokedIds));
        }
        return ops;
    }

    private List<Mono<?>> replaceScopesEvent(Long roleId, Map<String, SaveRoleGrantsCommand.ScopeItem> desired,
                                             List<PermissionScopeDomain> existing) {
        Map<String, PermissionScopeDomain> existingByClass = new HashMap<>();
        for (PermissionScopeDomain domain : existing) {
            existingByClass.put(domain.getTargetClass(), domain);
        }
        List<Mono<?>> ops = new ArrayList<>();
        for (Map.Entry<String, SaveRoleGrantsCommand.ScopeItem> entry : desired.entrySet()) {
            PermissionScopeDomain existingDomain = existingByClass.get(entry.getKey());
            SaveRoleGrantsCommand.ScopeItem item = entry.getValue();
            if (existingDomain != null && sameIds(existingDomain.getDeptIds(), item.getDeptIds())
                    && sameIds(existingDomain.getDeptTreeIds(), item.getDeptTreeIds())
                    && sameIds(existingDomain.getPostIds(), item.getPostIds())
                    && sameIds(existingDomain.getUserIds(), item.getUserIds())
                    && sameIds(existingDomain.getRoleIds(), item.getRoleIds())) {
                continue;
            }
            PermissionScopeEventCommand eventCommand = new PermissionScopeEventCommand();
            eventCommand.setRoleId(roleId);
            eventCommand.setTargetClass(entry.getKey());
            eventCommand.setDeptIds(item.getDeptIds());
            eventCommand.setDeptTreeIds(item.getDeptTreeIds());
            eventCommand.setPostIds(item.getPostIds());
            eventCommand.setUserIds(item.getUserIds());
            eventCommand.setRoleIds(item.getRoleIds());
            if (existingDomain == null) {
                PermissionScopeDomain domain = new PermissionScopeDomain();
                domain.setDeleteStatus(false);
                eventCommand.setEventAction(ActionDomainEvent.CREATED);
                ops.add(processAndSaveScope(domain, eventCommand));
            } else {
                Long scopeId = existingDomain.getPermissionScopeId().value();
                eventCommand.setEventAction(ActionDomainEvent.UPDATED);
                eventCommand.setEntityId(scopeId);
                eventCommand.setId(scopeId);
                ops.add(processAndSaveScope(existingDomain, eventCommand));
            }
        }
        for (PermissionScopeDomain domain : existing) {
            if (!desired.containsKey(domain.getTargetClass())) {
                Long scopeId = domain.getPermissionScopeId().value();
                PermissionScopeEventCommand eventCommand = new PermissionScopeEventCommand();
                eventCommand.setEventAction(ActionDomainEvent.DELETED);
                eventCommand.setEntityId(scopeId);
                eventCommand.setId(scopeId);
                ops.add(processAndSaveScope(domain, eventCommand));
            }
        }
        return ops;
    }

    private Mono<Long> processAndSaveScope(PermissionScopeDomain domain,
                                           PermissionScopeEventCommand eventCommand) {
        CommandProcessor<PermissionScopeDomain, PermissionScopeEventCommand> processor =
                CommandProcessorRegister.mappingCommandProcessor(eventCommand);
        List<DomainEvent> events = processor.process(domain, eventCommand);
        for (DomainEvent event : events) {
            domain.apply(event);
        }
        return permissionScopeDomainRepository.save(domain);
    }

    private static boolean sameIds(List<Long> left, List<Long> right) {
        List<Long> a = left == null ? List.of() : left;
        List<Long> b = right == null ? List.of() : right;
        return Objects.equals(a, b);
    }

    private List<Mono<?>> replaceScopesLegacy(Long roleId, Map<String, SaveRoleGrantsCommand.ScopeItem> desired,
                                              List<PermissionScopeEntity> existing) {
        Map<String, PermissionScopeEntity> existingByClass = new HashMap<>();
        for (PermissionScopeEntity entity : existing) {
            existingByClass.put(entity.getTargetClass(), entity);
        }
        List<Mono<?>> ops = new ArrayList<>();
        for (Map.Entry<String, SaveRoleGrantsCommand.ScopeItem> entry : desired.entrySet()) {
            PermissionScopeEntity entity = existingByClass.get(entry.getKey());
            boolean created = entity == null;
            if (created) {
                entity = new PermissionScopeEntity();
                entity.setRoleId(roleId);
                entity.setTargetClass(entry.getKey());
                entity.setDeleteStatus(false);
            }
            SaveRoleGrantsCommand.ScopeItem item = entry.getValue();
            String deptIds = writeIds(item.getDeptIds());
            String deptTreeIds = writeIds(item.getDeptTreeIds());
            String postIds = writeIds(item.getPostIds());
            String userIds = writeIds(item.getUserIds());
            String roleIds = writeIds(item.getRoleIds());
            if (!created && Objects.equals(entity.getDeptIds(), deptIds)
                    && Objects.equals(entity.getDeptTreeIds(), deptTreeIds)
                    && Objects.equals(entity.getPostIds(), postIds)
                    && Objects.equals(entity.getUserIds(), userIds)
                    && Objects.equals(entity.getRoleIds(), roleIds)) {
                continue;
            }
            entity.setDeptIds(deptIds);
            entity.setDeptTreeIds(deptTreeIds);
            entity.setPostIds(postIds);
            entity.setUserIds(userIds);
            entity.setRoleIds(roleIds);
            ops.add(permissionScopeRepository.save(entity));
        }
        for (PermissionScopeEntity entity : existing) {
            if (!desired.containsKey(entity.getTargetClass())) {
                entity.setDeleteStatus(true);
                ops.add(permissionScopeRepository.save(entity));
            }
        }
        return ops;
    }

    private boolean hasDuplicateId(List<Long> ids) {
        return ids != null && new HashSet<>(ids).size() != ids.size();
    }

    private String writeIds(List<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return null;
        }
        try {
            return objectMapper.writeValueAsString(ids);
        } catch (Exception ex) {
            throw new RuntimeException("Failed to write permission scope config", ex);
        }
    }

    public Mono<Void> cascadeDeleteByRoleIds(List<Long> roleIds) {
        if (CollectionUtils.isEmpty(roleIds)) {
            return Mono.empty();
        }
        if (eventMode()) {
            return inTransaction(() -> cascadeEvent(roleIds, PermissionRowDeleteTarget.ROLE, CascadeAction.DELETE))
                    .then(invalidateAfterCommit());
        }
        return permissionRowRepository.findByRoleIdInAndDeleteStatus(roleIds, false)
                .map(PermissionRowEntity::getId)
                .collectList()
                .flatMap(ids -> ids.isEmpty() ? Mono.empty() : deletePermissionRowDomainService.deleteByIds(ids))
                .then(invalidateGrantCaches());
    }

    public Mono<Void> cascadeRestoreByRoleIds(List<Long> roleIds) {
        if (CollectionUtils.isEmpty(roleIds)) {
            return Mono.empty();
        }
        if (eventMode()) {
            return inTransaction(() -> cascadeEvent(roleIds, PermissionRowDeleteTarget.ROLE, CascadeAction.RESTORE))
                    .then(invalidateAfterCommit());
        }
        return permissionRowRepository.findByRoleIdInAndDeleteStatus(roleIds, true)
                .map(PermissionRowEntity::getId)
                .collectList()
                .flatMap(ids -> ids.isEmpty() ? Mono.empty() : restorePermissionRowDomainService.restoreByIds(ids))
                .then(invalidateGrantCaches());
    }

    public Mono<Void> cascadeWipeByRoleIds(List<Long> roleIds) {
        if (CollectionUtils.isEmpty(roleIds)) {
            return Mono.empty();
        }
        if (eventMode()) {
            return inTransaction(() -> cascadeEvent(roleIds, PermissionRowDeleteTarget.ROLE, CascadeAction.WIPE))
                    .then(invalidateAfterCommit());
        }
        return permissionRowRepository.findByRoleIdIn(roleIds)
                .map(PermissionRowEntity::getId)
                .collectList()
                .flatMap(ids -> ids.isEmpty() ? Mono.empty() : wipePermissionRowDomainService.wipeByIds(ids))
                .then(invalidateGrantCaches());
    }

    public Mono<Void> cascadeDeleteByMenuIds(List<Long> menuIds) {
        if (CollectionUtils.isEmpty(menuIds)) {
            return Mono.empty();
        }
        if (eventMode()) {
            return inTransaction(() -> cascadeEvent(menuIds, PermissionRowDeleteTarget.MENU, CascadeAction.DELETE))
                    .then(invalidateAfterCommit());
        }
        return permissionRowRepository.findByMenuIdInAndDeleteStatus(menuIds, false)
                .map(PermissionRowEntity::getId)
                .collectList()
                .flatMap(ids -> ids.isEmpty() ? Mono.empty() : deletePermissionRowDomainService.deleteByIds(ids))
                .then(invalidateGrantCaches());
    }

    public Mono<Void> cascadeRestoreByMenuIds(List<Long> menuIds) {
        if (CollectionUtils.isEmpty(menuIds)) {
            return Mono.empty();
        }
        if (eventMode()) {
            return inTransaction(() -> cascadeEvent(menuIds, PermissionRowDeleteTarget.MENU, CascadeAction.RESTORE))
                    .then(invalidateAfterCommit());
        }
        return permissionRowRepository.findByMenuIdInAndDeleteStatus(menuIds, true)
                .map(PermissionRowEntity::getId)
                .collectList()
                .flatMap(ids -> ids.isEmpty() ? Mono.empty() : restorePermissionRowDomainService.restoreByIds(ids))
                .then(invalidateGrantCaches());
    }

    public Mono<Void> cascadeWipeByMenuIds(List<Long> menuIds) {
        if (CollectionUtils.isEmpty(menuIds)) {
            return Mono.empty();
        }
        if (eventMode()) {
            return inTransaction(() -> cascadeEvent(menuIds, PermissionRowDeleteTarget.MENU, CascadeAction.WIPE))
                    .then(invalidateAfterCommit());
        }
        return permissionRowRepository.findByMenuIdIn(menuIds)
                .map(PermissionRowEntity::getId)
                .collectList()
                .flatMap(ids -> ids.isEmpty() ? Mono.empty() : wipePermissionRowDomainService.wipeByIds(ids))
                .then(invalidateGrantCaches());
    }

    private enum PermissionRowDeleteTarget { ROLE, MENU }

    private enum CascadeAction { DELETE, RESTORE, WIPE }

    private Mono<Void> cascadeEvent(List<Long> targetIds, PermissionRowDeleteTarget target, CascadeAction action) {
        if (writeLookupQuerySupport == null) {
            return Mono.error(new IllegalStateException("Write lookup support is unavailable"));
        }
        List<Long> distinctTargets = targetIds.stream().filter(Objects::nonNull).distinct().toList();
        if (distinctTargets.isEmpty()) {
            return Mono.empty();
        }
        Mono<List<PermissionRowDomain>> rowCandidates = target == PermissionRowDeleteTarget.ROLE
                ? writeLookupQuerySupport.permissionRowsByRoles(distinctTargets)
                : writeLookupQuerySupport.permissionRowsByMenus(distinctTargets);
        Mono<List<PermissionScopeDomain>> scopeCandidates = target == PermissionRowDeleteTarget.ROLE
                ? writeLookupQuerySupport.permissionScopesByRoles(distinctTargets)
                : Mono.just(List.of());
        return rowCandidates
                .flatMap(preRows -> scopeCandidates
                        .flatMap(preScopes -> {
                            List<LockTarget> locks = new ArrayList<>();
                            for (Long targetId : distinctTargets) {
                                locks.add(LockTarget.query("PERMISSION_ROW",
                                        target == PermissionRowDeleteTarget.ROLE ? "ROLE" : "MENU",
                                        targetId));
                                if (target == PermissionRowDeleteTarget.ROLE) {
                                    locks.add(LockTarget.query("PERMISSION_SCOPE", "ROLE", targetId));
                                }
                            }
                            for (PermissionRowDomain row : preRows) {
                                if (row.getPermissionRowId() != null
                                        && row.getPermissionRowId().value() != null) {
                                    locks.add(LockTarget.marker("PERMISSION_ROW",
                                            row.getPermissionRowId().value()));
                                }
                            }
                            for (PermissionScopeDomain scope : preScopes) {
                                if (scope.getPermissionScopeId() != null
                                        && scope.getPermissionScopeId().value() != null) {
                                    locks.add(LockTarget.marker("PERMISSION_SCOPE",
                                            scope.getPermissionScopeId().value()));
                                }
                            }
                            return lockOrdered(locks)
                                    .then(rowCandidates)
                                    .flatMap(rows -> scopeCandidates
                                            .flatMap(scopes -> applyCascadeEvent(distinctTargets, target, action,
                                                    rows, scopes)));
                        }));
    }

    private Mono<Void> applyCascadeEvent(List<Long> targetIds, PermissionRowDeleteTarget target,
                                         CascadeAction action, List<PermissionRowDomain> rows,
                                         List<PermissionScopeDomain> scopes) {
        Set<Long> idSet = new HashSet<>(targetIds);
        List<Long> rowIds = rows.stream()
                .filter(domain -> {
                    PermissionRowBasicInfo info = domain.getPermissionRowBasicInfo();
                    if (info == null) {
                        return false;
                    }
                    Long key = target == PermissionRowDeleteTarget.ROLE ? info.roleId() : info.menuId();
                    if (key == null || !idSet.contains(key)) {
                        return false;
                    }
                    return switch (action) {
                        case DELETE -> !Boolean.TRUE.equals(domain.getDeleteStatus());
                        case RESTORE -> Boolean.TRUE.equals(domain.getDeleteStatus());
                        case WIPE -> true;
                    };
                })
                .map(domain -> domain.getPermissionRowId().value())
                .toList();
        List<Mono<?>> ops = new ArrayList<>();
        if (!rowIds.isEmpty()) {
            ops.add(switch (action) {
                case DELETE -> deletePermissionRowDomainService.deleteByIds(rowIds);
                case RESTORE -> restorePermissionRowDomainService.restoreByIds(rowIds);
                case WIPE -> wipePermissionRowDomainService.wipeByIds(rowIds);
            });
        }
        if (target == PermissionRowDeleteTarget.ROLE && permissionScopeDomainRepository != null) {
            for (PermissionScopeDomain scope : scopes) {
                if (scope.getRoleId() == null || !idSet.contains(scope.getRoleId())) {
                    continue;
                }
                boolean shouldApply = switch (action) {
                    case DELETE -> !Boolean.TRUE.equals(scope.getDeleteStatus());
                    case RESTORE -> Boolean.TRUE.equals(scope.getDeleteStatus());
                    case WIPE -> true;
                };
                if (!shouldApply) {
                    continue;
                }
                PermissionScopeEventCommand eventCommand = new PermissionScopeEventCommand();
                eventCommand.setEventAction(switch (action) {
                    case DELETE -> ActionDomainEvent.DELETED;
                    case RESTORE -> ActionDomainEvent.RESTORED;
                    case WIPE -> ActionDomainEvent.WIPED;
                });
                Long scopeId = scope.getPermissionScopeId().value();
                eventCommand.setEntityId(scopeId);
                eventCommand.setId(scopeId);
                if (action == CascadeAction.DELETE || action == CascadeAction.RESTORE) {
                    eventCommand.setRoleId(scope.getRoleId());
                    eventCommand.setTargetClass(scope.getTargetClass());
                    eventCommand.setDeptIds(scope.getDeptIds());
                    eventCommand.setDeptTreeIds(scope.getDeptTreeIds());
                    eventCommand.setPostIds(scope.getPostIds());
                    eventCommand.setUserIds(scope.getUserIds());
                    eventCommand.setRoleIds(scope.getRoleIds());
                }
                ops.add(processAndSaveScope(scope, eventCommand));
            }
        }
        if (ops.isEmpty()) {
            return Mono.empty();
        }
        return Flux.concat(ops).then();
    }

    private Mono<Void> invalidateGrantCaches() {
        return reactiveRedisCacheHelper.deleteCache("row:scope:*").onErrorResume(e -> Mono.empty())
                .then(reactiveRedisCacheHelper.deleteCache("user:*:menuWithPermissions").onErrorResume(e -> Mono.empty()))
                .then(reactiveRedisCacheHelper.deleteCache("user:*:menuWithoutPermissions").onErrorResume(e -> Mono.empty()))
                .then(reactiveRedisCacheHelper.deleteCache("auth:user:detail:*").onErrorResume(e -> Mono.empty()));
    }

    public Mono<Void> delete(List<Long> ids) {
        if (CollectionUtils.isEmpty(ids)) {
            return Mono.empty();
        }
        if (!eventMode()) {
            return deletePermissionRowDomainService.deleteByIds(ids);
        }
        List<LockTarget> locks = new ArrayList<>();
        ids.stream().filter(Objects::nonNull).distinct()
                .forEach(id -> locks.add(LockTarget.marker("PERMISSION_ROW", id)));
        return inTransaction(() -> lockOrdered(locks)
                .then(deletePermissionRowDomainService.deleteByIds(ids)))
                .then(invalidateAfterCommit());
    }

    public Mono<Void> restore(List<Long> ids) {
        if (CollectionUtils.isEmpty(ids)) {
            return Mono.empty();
        }
        if (!eventMode()) {
            return restorePermissionRowDomainService.restoreByIds(ids);
        }
        List<LockTarget> locks = new ArrayList<>();
        ids.stream().filter(Objects::nonNull).distinct()
                .forEach(id -> locks.add(LockTarget.marker("PERMISSION_ROW", id)));
        return inTransaction(() -> lockOrdered(locks)
                .then(restorePermissionRowDomainService.restoreByIds(ids)))
                .then(invalidateAfterCommit());
    }

    public Mono<Void> wipe(List<Long> ids) {
        if (CollectionUtils.isEmpty(ids)) {
            return Mono.empty();
        }
        if (!eventMode()) {
            return wipePermissionRowDomainService.wipeByIds(ids);
        }
        List<LockTarget> locks = new ArrayList<>();
        ids.stream().filter(Objects::nonNull).distinct()
                .forEach(id -> locks.add(LockTarget.marker("PERMISSION_ROW", id)));
        return inTransaction(() -> lockOrdered(locks)
                .then(wipePermissionRowDomainService.wipeByIds(ids)))
                .then(invalidateAfterCommit());
    }
}
