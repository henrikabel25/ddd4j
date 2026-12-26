package com.ddd4j.application.service.common;

import com.ddd4j.domain.dict.DictId;
import com.ddd4j.domain.dict.DictItemId;
import com.ddd4j.domain.dict.SysDictDomain;
import com.ddd4j.domain.dict.SysDictDomainRepository;
import com.ddd4j.domain.dict.SysDictItemDomain;
import com.ddd4j.domain.dict.SysDictItemDomainRepository;
import com.ddd4j.domain.menu.MenuId;
import com.ddd4j.domain.menu.SysMenuDomain;
import com.ddd4j.domain.menu.SysMenuDomainRepository;
import com.ddd4j.domain.permissionColumn.PermissionColumnRuleDomain;
import com.ddd4j.domain.permissionColumn.PermissionColumnRuleDomainRepository;
import com.ddd4j.domain.permissionColumn.PermissionColumnRuleId;
import com.ddd4j.domain.permissionRow.PermissionRowDomain;
import com.ddd4j.domain.permissionRow.PermissionRowDomainRepository;
import com.ddd4j.domain.permissionRow.PermissionRowId;
import com.ddd4j.domain.permissionRow.PermissionScopeDomain;
import com.ddd4j.domain.permissionRow.PermissionScopeDomainRepository;
import com.ddd4j.domain.permissionRow.PermissionScopeId;
import com.ddd4j.domain.post.EventSysPostDomainRepository;
import com.ddd4j.domain.post.PostId;
import com.ddd4j.domain.post.SysPostDomain;
import com.ddd4j.domain.role.RoleId;
import com.ddd4j.domain.role.SysRoleDomain;
import com.ddd4j.domain.role.SysRoleDomainRepository;
import com.ddd4j.domain.user.SysUserDomain;
import com.ddd4j.domain.user.SysUserDomainRepository;
import com.ddd4j.domain.user.SysUserPostDomain;
import com.ddd4j.domain.user.SysUserPostDomainRepository;
import com.ddd4j.domain.user.SysUserRoleDomain;
import com.ddd4j.domain.user.SysUserRoleDomainRepository;
import com.ddd4j.domain.user.UserId;
import com.ddd4j.domain.user.UserPostId;
import com.ddd4j.domain.user.UserRoleId;
import com.ddd4j.infrastructure.persistence.WriteLookupIndexStore;
import com.ddd4j.infrastructure.persistence.WriteLookupIndexSynchronizer;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.function.Predicate;

@Component
@RequiredArgsConstructor
public class WriteLookupQuerySupport {

    private final WriteLookupIndexStore indexStore;

    private final SysUserDomainRepository sysUserDomainRepository;

    private final SysUserRoleDomainRepository sysUserRoleDomainRepository;

    private final SysUserPostDomainRepository sysUserPostDomainRepository;

    private final SysRoleDomainRepository sysRoleDomainRepository;

    private final SysMenuDomainRepository sysMenuDomainRepository;

    private final EventSysPostDomainRepository eventSysPostDomainRepository;

    private final SysDictDomainRepository sysDictDomainRepository;

    private final SysDictItemDomainRepository sysDictItemDomainRepository;

    private final PermissionRowDomainRepository permissionRowDomainRepository;

    private final PermissionScopeDomainRepository permissionScopeDomainRepository;

    private final PermissionColumnRuleDomainRepository permissionColumnRuleDomainRepository;

    public Mono<Void> lockOwnerGuard() {
        return indexStore.lockOwnerGuard();
    }

    public Mono<Void> lockQueryKey(String entityType, String lookupType, String lookupKey) {
        return indexStore.lockQueryKey(entityType, lookupType, lookupKey);
    }

    public Mono<Void> lockEntityMarker(String entityType, Long entityId) {
        return indexStore.lockEntityMarker(entityType, entityId);
    }

    public Mono<SysUserDomain> loadUser(Long id) {
        return id == null ? Mono.empty() : sysUserDomainRepository.load(new UserId(id));
    }

    public Mono<SysRoleDomain> loadRole(Long id) {
        return id == null ? Mono.empty() : sysRoleDomainRepository.load(new RoleId(id));
    }

    public Mono<SysMenuDomain> loadMenu(Long id) {
        return id == null ? Mono.empty() : sysMenuDomainRepository.load(new MenuId(id));
    }

    public Mono<SysPostDomain> loadPost(Long id) {
        return id == null ? Mono.empty() : eventSysPostDomainRepository.load(new PostId(id));
    }

    public Mono<SysDictDomain> loadDict(Long id) {
        return id == null ? Mono.empty() : sysDictDomainRepository.load(new DictId(id));
    }

    public Mono<SysDictItemDomain> loadDictItem(Long id) {
        return id == null ? Mono.empty() : sysDictItemDomainRepository.load(new DictItemId(id));
    }

    public Mono<SysUserRoleDomain> loadUserRole(Long id) {
        return id == null ? Mono.empty() : sysUserRoleDomainRepository.load(new UserRoleId(id));
    }

    public Mono<SysUserPostDomain> loadUserPost(Long id) {
        return id == null ? Mono.empty() : sysUserPostDomainRepository.load(new UserPostId(id));
    }

    public Mono<PermissionRowDomain> loadPermissionRow(Long id) {
        return id == null ? Mono.empty() : permissionRowDomainRepository.load(new PermissionRowId(id));
    }

    public Mono<PermissionScopeDomain> loadPermissionScope(Long id) {
        return id == null ? Mono.empty() : permissionScopeDomainRepository.load(new PermissionScopeId(id));
    }

    public Mono<PermissionColumnRuleDomain> loadColumnRule(Long id) {
        return id == null ? Mono.empty() : permissionColumnRuleDomainRepository.load(new PermissionColumnRuleId(id));
    }

    public Mono<List<SysUserDomain>> usersByIds(Collection<Long> ids) {
        return loadAscending(ids, sysUserDomainRepository::load, UserId::new);
    }

    public Mono<List<SysUserDomain>> usersByUsername(String username) {
        return candidates(WriteLookupIndexSynchronizer.TYPE_SYS_USER, "USERNAME", username,
                sysUserDomainRepository::load, UserId::new);
    }

    public Mono<List<SysRoleDomain>> rolesByIds(Collection<Long> ids) {
        return loadAscending(ids, sysRoleDomainRepository::load, RoleId::new);
    }

    public Mono<List<SysRoleDomain>> rolesByCode(String roleCode) {
        return candidates(WriteLookupIndexSynchronizer.TYPE_SYS_ROLE, "ROLE_CODE", roleCode,
                sysRoleDomainRepository::load, RoleId::new);
    }

    public Mono<List<SysRoleDomain>> rolesByCodes(Collection<String> roleCodes) {
        if (roleCodes == null || roleCodes.isEmpty()) {
            return Mono.just(List.of());
        }
        List<Mono<List<Long>>> lookups = roleCodes.stream().filter(Objects::nonNull).distinct()
                .map(code -> indexStore.findCandidateIds(
                        WriteLookupIndexSynchronizer.TYPE_SYS_ROLE, "ROLE_CODE", code))
                .toList();
        return Flux.concat(lookups)
                .flatMapIterable(ids -> ids)
                .collectList()
                .flatMap(ids -> loadAscending(ids, sysRoleDomainRepository::load, RoleId::new));
    }

    public Mono<List<SysRoleDomain>> ownerRoles() {
        return candidates(WriteLookupIndexSynchronizer.TYPE_SYS_ROLE, "ROLE_OWNER", "1",
                sysRoleDomainRepository::load, RoleId::new);
    }

    public Mono<List<SysMenuDomain>> menusByApi(String api) {
        return candidates(WriteLookupIndexSynchronizer.TYPE_SYS_MENU, "API", api,
                sysMenuDomainRepository::load, MenuId::new);
    }

    public Mono<List<SysMenuDomain>> menusByComponent(String component) {
        return candidates(WriteLookupIndexSynchronizer.TYPE_SYS_MENU, "COMPONENT", component,
                sysMenuDomainRepository::load, MenuId::new);
    }

    public Mono<List<SysMenuDomain>> menusByParent(Long parentId) {
        if (parentId == null) {
            return Mono.just(List.of());
        }
        return candidates(WriteLookupIndexSynchronizer.TYPE_SYS_MENU, "PARENT", String.valueOf(parentId),
                sysMenuDomainRepository::load, MenuId::new);
    }

    public Mono<List<SysMenuDomain>> menusByIds(Collection<Long> ids) {
        return loadAscending(ids, sysMenuDomainRepository::load, MenuId::new);
    }

    public Mono<List<SysPostDomain>> postsByParent(Long parentId) {
        return candidates(WriteLookupIndexSynchronizer.TYPE_SYS_POST, "PARENT", String.valueOf(parentId),
                eventSysPostDomainRepository::load, PostId::new);
    }

    public Mono<List<SysDictItemDomain>> dictItemsByDicts(Collection<Long> dictIds) {
        return candidatesForIds(WriteLookupIndexSynchronizer.TYPE_SYS_DICT_ITEM, "DICT", dictIds,
                sysDictItemDomainRepository::load, DictItemId::new);
    }

    public Mono<List<SysDictItemDomain>> dictItemsByDict(Long dictId) {
        return candidates(WriteLookupIndexSynchronizer.TYPE_SYS_DICT_ITEM, "DICT", String.valueOf(dictId),
                sysDictItemDomainRepository::load, DictItemId::new);
    }

    public Mono<List<SysUserRoleDomain>> userRolesByUsers(Collection<Long> userIds) {
        return candidatesForIds(WriteLookupIndexSynchronizer.TYPE_SYS_USER_ROLE, "USER", userIds,
                sysUserRoleDomainRepository::load, UserRoleId::new);
    }

    public Mono<List<SysUserRoleDomain>> userRolesByUser(Long userId) {
        return candidates(WriteLookupIndexSynchronizer.TYPE_SYS_USER_ROLE, "USER", String.valueOf(userId),
                sysUserRoleDomainRepository::load, UserRoleId::new);
    }

    public Mono<List<SysUserRoleDomain>> userRolesByRole(Long roleId) {
        return candidates(WriteLookupIndexSynchronizer.TYPE_SYS_USER_ROLE, "ROLE", String.valueOf(roleId),
                sysUserRoleDomainRepository::load, UserRoleId::new);
    }

    public Mono<List<SysUserRoleDomain>> userRolesByRoles(Collection<Long> roleIds) {
        return candidatesForIds(WriteLookupIndexSynchronizer.TYPE_SYS_USER_ROLE, "ROLE", roleIds,
                sysUserRoleDomainRepository::load, UserRoleId::new);
    }

    public Mono<List<SysUserPostDomain>> userPostsByUser(Long userId) {
        return candidates(WriteLookupIndexSynchronizer.TYPE_SYS_USER_POST, "USER", String.valueOf(userId),
                sysUserPostDomainRepository::load, UserPostId::new);
    }

    public Mono<List<SysUserPostDomain>> userPostsByUsers(Collection<Long> userIds) {
        return candidatesForIds(WriteLookupIndexSynchronizer.TYPE_SYS_USER_POST, "USER", userIds,
                sysUserPostDomainRepository::load, UserPostId::new);
    }

    public Mono<List<SysUserPostDomain>> userPostsByPost(Long postId) {
        return candidates(WriteLookupIndexSynchronizer.TYPE_SYS_USER_POST, "POST", String.valueOf(postId),
                sysUserPostDomainRepository::load, UserPostId::new);
    }

    public Mono<List<PermissionRowDomain>> permissionRowsByRole(Long roleId) {
        return candidates(WriteLookupIndexSynchronizer.TYPE_PERMISSION_ROW, "ROLE", String.valueOf(roleId),
                permissionRowDomainRepository::load, PermissionRowId::new);
    }

    public Mono<List<PermissionRowDomain>> permissionRowsByRoles(Collection<Long> roleIds) {
        return candidatesForIds(WriteLookupIndexSynchronizer.TYPE_PERMISSION_ROW, "ROLE", roleIds,
                permissionRowDomainRepository::load, PermissionRowId::new);
    }

    public Mono<List<PermissionRowDomain>> permissionRowsByMenu(Long menuId) {
        return candidates(WriteLookupIndexSynchronizer.TYPE_PERMISSION_ROW, "MENU", String.valueOf(menuId),
                permissionRowDomainRepository::load, PermissionRowId::new);
    }

    public Mono<List<PermissionRowDomain>> permissionRowsByMenus(Collection<Long> menuIds) {
        return candidatesForIds(WriteLookupIndexSynchronizer.TYPE_PERMISSION_ROW, "MENU", menuIds,
                permissionRowDomainRepository::load, PermissionRowId::new);
    }

    public Mono<List<PermissionScopeDomain>> permissionScopesByRole(Long roleId) {
        return candidates(WriteLookupIndexSynchronizer.TYPE_PERMISSION_SCOPE, "ROLE", String.valueOf(roleId),
                permissionScopeDomainRepository::load, PermissionScopeId::new);
    }

    public Mono<List<PermissionScopeDomain>> permissionScopesByRoles(Collection<Long> roleIds) {
        return candidatesForIds(WriteLookupIndexSynchronizer.TYPE_PERMISSION_SCOPE, "ROLE", roleIds,
                permissionScopeDomainRepository::load, PermissionScopeId::new);
    }

    public Mono<List<PermissionColumnRuleDomain>> columnRulesByTarget(String targetClass) {
        return candidates(WriteLookupIndexSynchronizer.TYPE_PERMISSION_COLUMN, "TARGET", targetClass,
                permissionColumnRuleDomainRepository::load, PermissionColumnRuleId::new);
    }

    public Mono<List<PermissionColumnRuleDomain>> columnRulesByMenu(Long menuId) {
        return candidates(WriteLookupIndexSynchronizer.TYPE_PERMISSION_COLUMN, "MENU", String.valueOf(menuId),
                permissionColumnRuleDomainRepository::load, PermissionColumnRuleId::new);
    }

    public Mono<List<PermissionColumnRuleDomain>> columnRulesByMenus(Collection<Long> menuIds) {
        return candidatesForIds(WriteLookupIndexSynchronizer.TYPE_PERMISSION_COLUMN, "MENU", menuIds,
                permissionColumnRuleDomainRepository::load, PermissionColumnRuleId::new);
    }

    public Mono<List<PermissionColumnRuleDomain>> columnRulesByAnySubject(Collection<Long> roleIds,
                                                                         Collection<Long> deptIds,
                                                                         Collection<Long> postIds,
                                                                         Collection<Long> userIds) {
        List<Mono<List<Long>>> lookups = new ArrayList<>();
        addSubjectLookups(lookups, "SUBJECT_ROLE", roleIds);
        addSubjectLookups(lookups, "SUBJECT_DEPT", deptIds);
        addSubjectLookups(lookups, "SUBJECT_POST", postIds);
        addSubjectLookups(lookups, "SUBJECT_USER", userIds);
        if (lookups.isEmpty()) {
            return Mono.just(List.of());
        }
        return Flux.concat(lookups)
                .flatMapIterable(ids -> ids)
                .collectList()
                .flatMap(ids -> loadAscending(ids, permissionColumnRuleDomainRepository::load,
                        PermissionColumnRuleId::new));
    }

    public Mono<List<Long>> menuSubtreeIds(Collection<Long> rootIds, Predicate<SysMenuDomain> traversalFilter) {
        LinkedHashSet<Long> all = new LinkedHashSet<>();
        if (rootIds != null) {
            rootIds.stream().filter(Objects::nonNull).forEach(all::add);
        }
        Deque<Long> queue = new ArrayDeque<>(all);
        return expandMenuQueue(queue, all, traversalFilter);
    }

    public Mono<List<Long>> postSubtreeIds(Long rootId) {
        if (rootId == null) {
            return Mono.just(List.of());
        }
        return loadPost(rootId).flatMap(root -> {
            if (root == null) {
                return Mono.just(List.of());
            }
            LinkedHashSet<Long> result = new LinkedHashSet<>();
            Set<Long> visited = new HashSet<>();
            result.add(rootId);
            visited.add(rootId);
            return expandPostChildren(rootId, result, visited).thenReturn(List.copyOf(result));
        });
    }

    private Mono<List<Long>> expandMenuQueue(Deque<Long> queue, Set<Long> all,
                                             Predicate<SysMenuDomain> traversalFilter) {
        if (queue.isEmpty()) {
            return Mono.just(List.copyOf(all));
        }
        Long parentId = queue.poll();
        return menusByParent(parentId).flatMap(children -> {
            for (SysMenuDomain child : children) {
                if (child == null || child.getMenuId() == null || child.getMenuId().value() == null) {
                    continue;
                }
                if (traversalFilter != null && !traversalFilter.test(child)) {
                    continue;
                }
                Long childId = child.getMenuId().value();
                if (all.add(childId)) {
                    queue.add(childId);
                }
            }
            return expandMenuQueue(queue, all, traversalFilter);
        });
    }

    private Mono<Void> expandPostChildren(Long parentId, LinkedHashSet<Long> result, Set<Long> visited) {
        return postsByParent(parentId).flatMap(children -> Flux.fromIterable(children)
                .concatMap(child -> {
                    if (child == null || child.getId() == null || child.getId().value() == null) {
                        return Mono.empty();
                    }
                    Long childId = child.getId().value();
                    if (!visited.add(childId)) {
                        return Mono.empty();
                    }
                    result.add(childId);
                    return expandPostChildren(childId, result, visited);
                })
                .then());
    }

    private void addSubjectLookups(List<Mono<List<Long>>> lookups, String lookupType,
                                   Collection<Long> subjectIds) {
        if (subjectIds == null) {
            return;
        }
        subjectIds.stream().filter(Objects::nonNull).distinct()
                .forEach(id -> lookups.add(indexStore.findCandidateIds(
                        WriteLookupIndexSynchronizer.TYPE_PERMISSION_COLUMN, lookupType, String.valueOf(id))));
    }

    public Mono<List<PermissionColumnRuleDomain>> columnRulesBySubject(String lookupType, Long subjectId) {
        return columnRulesBySubjects(lookupType, List.of(subjectId));
    }

    public Mono<List<PermissionColumnRuleDomain>> columnRulesBySubjects(String lookupType, Collection<Long> subjectIds) {
        return candidatesForIds(WriteLookupIndexSynchronizer.TYPE_PERMISSION_COLUMN, lookupType, subjectIds,
                permissionColumnRuleDomainRepository::load, PermissionColumnRuleId::new);
    }

    public <T> Mono<List<T>> loadOrdered(Collection<Long> ids, Function<Long, Mono<T>> loader) {
        if (ids == null || ids.isEmpty()) {
            return Mono.just(List.of());
        }
        Set<Long> ordered = new LinkedHashSet<>();
        ids.stream().filter(id -> id != null && id > 0).forEach(ordered::add);
        return Flux.fromIterable(ordered)
                .concatMap(id -> loader.apply(id).filter(Objects::nonNull))
                .collectList();
    }

    private <T, ID> Mono<List<T>> candidates(String entityType, String lookupType, String lookupKey,
                                             Function<ID, Mono<T>> loader, Function<Long, ID> idFactory) {
        if (lookupKey == null) {
            return Mono.just(List.of());
        }
        return indexStore.findCandidateIds(entityType, lookupType, lookupKey)
                .flatMap(ids -> loadAscending(ids, loader, idFactory));
    }

    private <T, ID> Mono<List<T>> candidatesForIds(String entityType, String lookupType,
                                                   Collection<Long> rawIds,
                                                   Function<ID, Mono<T>> loader,
                                                   Function<Long, ID> idFactory) {
        if (rawIds == null || rawIds.isEmpty()) {
            return Mono.just(List.of());
        }
        List<Long> ids = rawIds.stream().filter(Objects::nonNull).distinct().toList();
        return Flux.fromIterable(ids)
                .concatMap(id -> indexStore.findCandidateIds(entityType, lookupType, String.valueOf(id)))
                .flatMapIterable(list -> list)
                .collectList()
                .flatMap(candidateIds -> loadAscending(candidateIds, loader, idFactory));
    }

    private <T, ID> Mono<List<T>> loadAscending(Collection<Long> rawIds, Function<ID, Mono<T>> loader,
                                                Function<Long, ID> idFactory) {
        if (rawIds == null || rawIds.isEmpty()) {
            return Mono.just(List.of());
        }
        TreeSet<Long> sorted = new TreeSet<>();
        rawIds.stream().filter(id -> id != null && id > 0).forEach(sorted::add);
        return Flux.fromIterable(new ArrayList<>(sorted))
                .concatMap(id -> loader.apply(idFactory.apply(id)).filter(Objects::nonNull))
                .collectList();
    }
}
