package com.ddd4j.application.service.role;

import com.ddd4j.application.service.common.WriteLookupQuerySupport;
import com.ddd4j.domain.CommandProcessor;
import com.ddd4j.domain.CommandProcessorRegister;
import com.ddd4j.domain.DomainEvent;
import com.ddd4j.domain.permissionColumn.PermissionColumnRuleBasicInfo;
import com.ddd4j.domain.permissionColumn.PermissionColumnRuleDomain;
import com.ddd4j.domain.permissionRow.PermissionRowDomain;
import com.ddd4j.domain.permissionRow.PermissionScopeDomain;
import com.ddd4j.domain.role.RoleId;
import com.ddd4j.domain.role.SysRoleDomain;
import com.ddd4j.domain.role.SysRoleDomainRepository;
import com.ddd4j.domain.role.commands.SysRoleEventCommand;
import com.ddd4j.domain.user.SysUserRoleDomain;
import com.ddd4j.domain.user.SysUserRoleDomainRepository;
import com.ddd4j.domain.user.UserRoleId;
import com.ddd4j.domain.user.commands.SysUserRoleEventCommand;
import com.ddd4j.infrastructure.cache.util.ReactiveRedisCacheHelper;
import org.springframework.transaction.reactive.TransactionSynchronization;
import org.springframework.transaction.reactive.TransactionSynchronizationManager;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

final class RoleWriteSupport {

    static final String TYPE_SYS_ROLE = "SYS_ROLE";
    static final String TYPE_SYS_USER_ROLE = "SYS_USER_ROLE";
    static final String TYPE_PERMISSION_ROW = "PERMISSION_ROW";
    static final String TYPE_PERMISSION_SCOPE = "PERMISSION_SCOPE";
    static final String TYPE_PERMISSION_COLUMN = "PERMISSION_COLUMN";

    private RoleWriteSupport() {
    }

    record LockTarget(String entityType, String lookupType, String lookupKey, Long entityId) {
        static LockTarget query(String entityType, String lookupType, Object lookupKey) {
            return new LockTarget(entityType, lookupType, String.valueOf(lookupKey), 0L);
        }

        static LockTarget marker(String entityType, Long entityId) {
            return new LockTarget(entityType, "ENTITY", "1", entityId);
        }
    }

    static Mono<SysRoleDomain> loadRole(SysRoleDomainRepository repository, Long roleId) {
        if (repository == null || roleId == null) {
            return Mono.empty();
        }
        Mono<SysRoleDomain> loaded = repository.load(new RoleId(roleId));
        return loaded == null ? Mono.empty() : loaded;
    }

    static Mono<SysUserRoleDomain> loadLink(SysUserRoleDomainRepository repository, Long linkId) {
        if (repository == null || linkId == null) {
            return Mono.empty();
        }
        Mono<SysUserRoleDomain> loaded = repository.load(new UserRoleId(linkId));
        return loaded == null ? Mono.empty() : loaded;
    }

    static <T> Mono<List<T>> safeList(Mono<List<T>> source) {
        if (source == null) {
            return Mono.just(List.of());
        }
        return source.defaultIfEmpty(List.of()).map(list -> list == null ? List.of() : list);
    }

    static Mono<Void> lockOwnerGuard(WriteLookupQuerySupport support) {
        if (support == null) {
            return Mono.empty();
        }
        Mono<Void> lock = support.lockOwnerGuard();
        return lock == null ? Mono.empty() : lock;
    }

    static Mono<Void> lockOrdered(WriteLookupQuerySupport support, List<LockTarget> targets) {
        if (support == null || targets == null || targets.isEmpty()) {
            return Mono.empty();
        }
        List<LockTarget> sorted = targets.stream()
                .filter(target -> target != null && target.entityType() != null
                        && target.lookupType() != null && target.lookupKey() != null
                        && target.entityId() != null)
                .filter(target -> !"ENTITY".equals(target.lookupType()) || target.entityId() > 0)
                .distinct()
                .sorted(Comparator.comparing(LockTarget::entityType)
                        .thenComparing(LockTarget::lookupType)
                        .thenComparing(LockTarget::lookupKey)
                        .thenComparing(LockTarget::entityId))
                .toList();
        if (sorted.isEmpty()) {
            return Mono.empty();
        }
        return Flux.fromIterable(sorted)
                .concatMap(target -> {
                    Mono<Void> lock = "ENTITY".equals(target.lookupType())
                            ? support.lockEntityMarker(target.entityType(), target.entityId())
                            : support.lockQueryKey(target.entityType(), target.lookupType(), target.lookupKey());
                    return lock == null ? Mono.empty() : lock;
                })
                .then();
    }

    static void addRoleCoreLocks(List<LockTarget> locks, Long roleId, String roleCode) {
        if (roleId != null && roleId > 0) {
            locks.add(LockTarget.marker(TYPE_SYS_ROLE, roleId));
        }
        if (roleCode != null && !roleCode.isBlank()) {
            locks.add(LockTarget.query(TYPE_SYS_ROLE, "ROLE_CODE", roleCode));
        }
    }

    static void addRoleCascadeLocks(List<LockTarget> locks, Long roleId, String roleCode) {
        addRoleCoreLocks(locks, roleId, roleCode);
        if (roleId != null && roleId > 0) {
            locks.add(LockTarget.query(TYPE_SYS_USER_ROLE, "ROLE", roleId));
            locks.add(LockTarget.query(TYPE_PERMISSION_ROW, "ROLE", roleId));
            locks.add(LockTarget.query(TYPE_PERMISSION_SCOPE, "ROLE", roleId));
            locks.add(LockTarget.query(TYPE_PERMISSION_COLUMN, "SUBJECT_ROLE", roleId));
        }
    }

    static void addRoleOwnerLock(List<LockTarget> locks) {
        locks.add(LockTarget.query(TYPE_SYS_ROLE, "ROLE_OWNER", "1"));
    }

    record CascadeFacts(List<SysRoleDomain> roles,
                        List<SysUserRoleDomain> links,
                        List<PermissionRowDomain> rows,
                        List<PermissionScopeDomain> scopes,
                        List<PermissionColumnRuleDomain> rules) {
    }

    record TargetRole(Long roleId, SysRoleDomain domain) {
    }

    static Mono<CascadeFacts> prefetchCascadeFacts(SysRoleDomainRepository roleRepository,
                                                    WriteLookupQuerySupport support,
                                                    List<Long> roleIds) {
        Mono<List<SysRoleDomain>> roles = Flux.fromIterable(roleIds)
                .concatMap(id -> loadRole(roleRepository, id))
                .collectList();
        if (support == null) {
            return roles.map(list -> new CascadeFacts(list, List.of(), List.of(), List.of(), List.of()));
        }
        Mono<List<SysUserRoleDomain>> links = safeList(support.userRolesByRoles(roleIds));
        Mono<List<PermissionRowDomain>> rows = safeList(support.permissionRowsByRoles(roleIds));
        Mono<List<PermissionScopeDomain>> scopes = safeList(support.permissionScopesByRoles(roleIds));
        Mono<List<PermissionColumnRuleDomain>> rules =
                safeList(support.columnRulesBySubjects("SUBJECT_ROLE", roleIds));
        return Mono.zip(roles, links, rows, scopes, rules)
                .map(tuple -> new CascadeFacts(tuple.getT1(), tuple.getT2(), tuple.getT3(),
                        tuple.getT4(), tuple.getT5()));
    }

    static List<LockTarget> buildCascadeLocks(List<Long> roleIds, CascadeFacts facts) {
        List<LockTarget> locks = new ArrayList<>();
        Map<Long, String> roleCodes = new HashMap<>();
        if (facts != null && facts.roles() != null) {
            for (SysRoleDomain role : facts.roles()) {
                if (role != null && role.getRoleId() != null && role.getRoleId().value() != null) {
                    String code = role.getRoleBasicInfo() != null
                            ? role.getRoleBasicInfo().roleCode() : null;
                    roleCodes.put(role.getRoleId().value(), code);
                }
            }
        }
        for (Long roleId : roleIds) {
            addRoleCascadeLocks(locks, roleId, roleCodes.get(roleId));
        }
        addRoleOwnerLock(locks);
        if (facts == null) {
            return locks;
        }
        if (facts.links() != null) {
            facts.links().forEach(link -> addLinkLocks(locks, link));
        }
        if (facts.rows() != null) {
            facts.rows().forEach(row -> addRowLocks(locks, row));
        }
        if (facts.scopes() != null) {
            facts.scopes().forEach(scope -> addScopeLocks(locks, scope));
        }
        if (facts.rules() != null) {
            facts.rules().forEach(rule -> addRuleLocks(locks, rule));
        }
        return locks;
    }

    static void addLinkLocks(List<LockTarget> locks, SysUserRoleDomain link) {
        if (link == null) {
            return;
        }
        if (link.getUserRoleId() != null && link.getUserRoleId().value() != null) {
            locks.add(LockTarget.marker(TYPE_SYS_USER_ROLE, link.getUserRoleId().value()));
        }
        if (link.getRoleId() != null && link.getRoleId().value() != null) {
            locks.add(LockTarget.query(TYPE_SYS_USER_ROLE, "ROLE", link.getRoleId().value()));
        }
        if (link.getUserId() != null && link.getUserId().value() != null) {
            locks.add(LockTarget.query(TYPE_SYS_USER_ROLE, "USER", link.getUserId().value()));
        }
    }

    static void addRowLocks(List<LockTarget> locks, PermissionRowDomain row) {
        if (row == null) {
            return;
        }
        if (row.getPermissionRowId() != null && row.getPermissionRowId().value() != null) {
            locks.add(LockTarget.marker(TYPE_PERMISSION_ROW, row.getPermissionRowId().value()));
        }
        if (row.getPermissionRowBasicInfo() != null) {
            if (row.getPermissionRowBasicInfo().roleId() != null) {
                locks.add(LockTarget.query(TYPE_PERMISSION_ROW, "ROLE", row.getPermissionRowBasicInfo().roleId()));
            }
            if (row.getPermissionRowBasicInfo().menuId() != null) {
                locks.add(LockTarget.query(TYPE_PERMISSION_ROW, "MENU", row.getPermissionRowBasicInfo().menuId()));
            }
        }
    }

    static void addScopeLocks(List<LockTarget> locks, PermissionScopeDomain scope) {
        if (scope == null) {
            return;
        }
        if (scope.getPermissionScopeId() != null && scope.getPermissionScopeId().value() != null) {
            locks.add(LockTarget.marker(TYPE_PERMISSION_SCOPE, scope.getPermissionScopeId().value()));
        }
        if (scope.getRoleId() != null) {
            locks.add(LockTarget.query(TYPE_PERMISSION_SCOPE, "ROLE", scope.getRoleId()));
        }
    }

    static void addRuleLocks(List<LockTarget> locks, PermissionColumnRuleDomain rule) {
        if (rule == null) {
            return;
        }
        if (rule.getPermissionColumnRuleId() != null && rule.getPermissionColumnRuleId().value() != null) {
            locks.add(LockTarget.marker(TYPE_PERMISSION_COLUMN, rule.getPermissionColumnRuleId().value()));
        }
        if (rule.getMenuId() != null) {
            locks.add(LockTarget.query(TYPE_PERMISSION_COLUMN, "MENU", rule.getMenuId()));
        }
        PermissionColumnRuleBasicInfo info = rule.getPermissionColumnRuleBasicInfo();
        if (info == null) {
            return;
        }
        if (info.targetClass() != null && !info.targetClass().isBlank()) {
            locks.add(LockTarget.query(TYPE_PERMISSION_COLUMN, "TARGET", info.targetClass()));
        }
        addSubjectLockList(locks, "SUBJECT_ROLE", info.roleIds());
        addSubjectLockList(locks, "SUBJECT_DEPT", info.deptIds());
        addSubjectLockList(locks, "SUBJECT_DEPT", info.deptTreeIds());
        addSubjectLockList(locks, "SUBJECT_POST", info.postIds());
        addSubjectLockList(locks, "SUBJECT_USER", info.userIds());
    }

    private static void addSubjectLockList(List<LockTarget> locks, String lookupType, List<Long> ids) {
        if (ids == null) {
            return;
        }
        for (Long id : ids) {
            if (id != null) {
                locks.add(LockTarget.query(TYPE_PERMISSION_COLUMN, lookupType, id));
            }
        }
    }

    static Mono<Void> saveRoleAction(SysRoleDomainRepository repository, SysRoleDomain domain,
                                     Long roleId, String action) {
        SysRoleEventCommand command = new SysRoleEventCommand();
        command.setEventAction(action);
        command.setEntityId(roleId);
        command.setId(roleId);
        CommandProcessor<SysRoleDomain, SysRoleEventCommand> processor =
                CommandProcessorRegister.mappingCommandProcessor(command);
        List<DomainEvent> events = processor.process(domain, command);
        if (events != null) {
            for (DomainEvent event : events) {
                domain.apply(event);
            }
        }
        Mono<Long> saved = repository.save(domain);
        return saved == null ? Mono.empty() : saved.then();
    }

    static Mono<Void> saveLinkAction(SysUserRoleDomainRepository repository, SysUserRoleDomain link,
                                     Long linkId, String action) {
        SysUserRoleEventCommand command = new SysUserRoleEventCommand();
        command.setEventAction(action);
        command.setEntityId(linkId);
        command.setId(linkId);
        CommandProcessor<SysUserRoleDomain, SysUserRoleEventCommand> processor =
                CommandProcessorRegister.mappingCommandProcessor(command);
        List<DomainEvent> events = processor.process(link, command);
        if (events != null) {
            for (DomainEvent event : events) {
                link.apply(event);
            }
        }
        Mono<Long> saved = repository.save(link);
        return saved == null ? Mono.empty() : saved.then();
    }

    static Mono<Void> invalidateAfterCommit(ReactiveRedisCacheHelper cacheHelper) {
        if (cacheHelper == null) {
            return Mono.empty();
        }
        return TransactionSynchronizationManager.forCurrentTransaction()
                .map(manager -> {
                    if (manager.isSynchronizationActive()) {
                        manager.registerSynchronization(new TransactionSynchronization() {
                            @Override
                            public Mono<Void> afterCommit() {
                                return invalidateRoleCaches(cacheHelper).onErrorResume(e -> Mono.empty());
                            }
                        });
                        return true;
                    }
                    return false;
                })
                .onErrorResume(e -> Mono.just(false))
                .defaultIfEmpty(false)
                .flatMap(registered -> registered ? Mono.empty() : invalidateRoleCaches(cacheHelper));
    }

    private static Mono<Void> invalidateRoleCaches(ReactiveRedisCacheHelper cacheHelper) {
        return deleteCache(cacheHelper, "row:scope:*")
                .then(deleteCache(cacheHelper, "col:scope:*"))
                .then(deleteCache(cacheHelper, "user:*:menuWithPermissions"))
                .then(deleteCache(cacheHelper, "user:*:menuWithoutPermissions"))
                .then(deleteCache(cacheHelper, "auth:user:detail:*"));
    }

    private static Mono<Void> deleteCache(ReactiveRedisCacheHelper cacheHelper, String pattern) {
        Mono<Void> result = cacheHelper.deleteCache(pattern);
        return result == null ? Mono.empty() : result.onErrorResume(e -> Mono.empty());
    }

    static List<Long> distinctIds(List<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }
        return ids.stream().filter(Objects::nonNull).distinct().toList();
    }

    static <T> List<T> nonNullList(List<T> list) {
        if (list == null) {
            return List.of();
        }
        List<T> result = new ArrayList<>();
        for (T item : list) {
            if (item != null) {
                result.add(item);
            }
        }
        return result;
    }
}
