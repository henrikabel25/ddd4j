package com.ddd4j.application.service.permissionRow;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ddd4j.application.service.menu.SysMenuQueryService;
import com.ddd4j.application.service.permissionColumn.ScannedClass;
import com.ddd4j.application.service.permissionColumn.dto.DataClassSummaryView;
import com.ddd4j.application.service.permissionColumn.ScanBaseline;
import com.ddd4j.application.service.permissionRow.dto.*;
import com.ddd4j.domain.permissionRow.exception.PermissionRowRoleIdNullException;
import com.ddd4j.domain.user.exception.UserNotFoundException;
import com.ddd4j.domain.util.PageResponse;
import com.ddd4j.infrastructure.persistence.entity.PermissionRowEntity;
import com.ddd4j.infrastructure.persistence.entity.PermissionScopeEntity;
import com.ddd4j.infrastructure.persistence.entity.SysDeptEntity;
import com.ddd4j.infrastructure.persistence.entity.SysMenuEntity;
import com.ddd4j.infrastructure.persistence.entity.SysPostEntity;
import com.ddd4j.infrastructure.persistence.entity.SysRoleEntity;
import com.ddd4j.infrastructure.persistence.entity.SysUserEntity;
import com.ddd4j.infrastructure.persistence.entity.SysUserRoleEntity;
import com.ddd4j.infrastructure.persistence.r2dbc.PermissionRowRepository;
import com.ddd4j.infrastructure.persistence.r2dbc.PermissionScopeRepository;
import com.ddd4j.infrastructure.persistence.r2dbc.SysRoleRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.r2dbc.core.R2dbcEntityTemplate;
import org.springframework.data.relational.core.query.Criteria;
import org.springframework.data.relational.core.query.Query;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class PermissionRowQueryService {

    private static final TypeReference<List<Long>> LONG_LIST = new TypeReference<>() {
    };

    private static final String ADMIN_ROLE_CODE = "ADMIN";

    private final R2dbcEntityTemplate r2dbcEntityTemplate;

    private final PermissionRowViewMapStruct mapStruct;

    private final SysMenuQueryService sysMenuQueryService;

    private final PermissionRowRepository permissionRowRepository;

    private final PermissionScopeRepository permissionScopeRepository;

    private final ScanBaseline scanBaseline;

    private final SysRoleRepository sysRoleRepository;

    private final RowScopeResolver rowScopeResolver;

    private final ObjectMapper objectMapper;

    public Mono<GrantConsoleView> grantConsole(Long roleId) {
        if (roleId == null) {
            return Mono.error(new PermissionRowRoleIdNullException());
        }
        Mono<List<com.ddd4j.application.service.menu.dto.SysMenuView>> menuTree = sysMenuQueryService.getMenuTreeWithPermission();

        Mono<List<PermissionRowEntity>> rows = permissionRowRepository
                .findByRoleIdAndDeleteStatus(roleId, false)
                .collectList();

        Mono<List<PermissionScopeEntity>> scopeRows = permissionScopeRepository
                .findByRoleIdInAndDeleteStatus(List.of(roleId), false)
                .collectList();

        return Mono.zip(menuTree, rows, scopeRows).map(tuple -> {
            Map<Long, PermissionRowScopeView> map = new HashMap<>();
            for (PermissionRowEntity row : tuple.getT2()) {
                map.put(row.getMenuId(), toScopeView(row.getDeptIds(), row.getDeptTreeIds(),
                        row.getPostIds(), row.getUserIds(), null));
            }
            Map<String, PermissionRowScopeView> classScopes = new HashMap<>();
            for (PermissionScopeEntity row : tuple.getT3()) {
                classScopes.put(row.getTargetClass(), toScopeView(row.getDeptIds(), row.getDeptTreeIds(),
                        row.getPostIds(), row.getUserIds(), row.getRoleIds()));
            }
            GrantConsoleView view = new GrantConsoleView();
            view.setMenuTree(tuple.getT1());
            view.setScopes(map);
            view.setClassScopes(classScopes);
            view.setScopeClasses(scopeClassOptions(classScopes.keySet()));
            view.setCheckedMenuIds(map.keySet().stream().toList());
            view.setVersion(GrantVersionStamp.of(tuple.getT2(), tuple.getT3()));
            return view;
        });
    }

    private List<DataClassSummaryView> scopeClassOptions(Collection<String> storedClasses) {
        List<DataClassSummaryView> options = new ArrayList<>();
        Set<String> listed = new HashSet<>();
        for (ScannedClass scanned : scanBaseline.current().sortedClasses()) {
            if (scanned.source() != ScannedClass.Source.VIEW) {
                continue;
            }
            options.add(classOption(scanned.className(), scanned.simpleName(),
                    scanned.pagePaths(), true));
            listed.add(scanned.className());
        }
        List<String> stale = storedClasses.stream()
                .filter(name -> name != null && !listed.contains(name))
                .sorted()
                .toList();
        for (String className : stale) {
            int last = className.lastIndexOf('.');
            options.add(classOption(className, last < 0 ? className : className.substring(last + 1),
                    Set.of(), false));
        }
        return options;
    }

    private DataClassSummaryView classOption(String className, String simpleName,
                                             Set<String> pagePaths, boolean known) {
        DataClassSummaryView option = new DataClassSummaryView();
        option.setTargetClass(className);
        option.setSimpleName(simpleName);
        option.setPagePaths(new ArrayList<>(pagePaths));
        option.setKnown(known);
        return option;
    }

    private PermissionRowScopeView toScopeView(String deptIds, String deptTreeIds, String postIds, String userIds,
                                               String roleIds) {
        PermissionRowScopeView scope = new PermissionRowScopeView();
        scope.setDeptIds(readIds(deptIds));
        scope.setDeptTreeIds(readIds(deptTreeIds));
        scope.setPostIds(readIds(postIds));
        scope.setUserIds(readIds(userIds));
        scope.setRoleIds(readIds(roleIds));
        return scope;
    }

    private List<Long> readIds(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return objectMapper.readValue(json, LONG_LIST);
        } catch (Exception ex) {
            throw new RuntimeException("Failed to read permission row scope config", ex);
        }
    }

    /**
     * Effect preview: read-only — roles, button grants, each role scope with ids turned
     * into names, and the union across roles.
     * ADMIN holders are unrestricted (admin=true, no menu detail expanded).
     */
    public Mono<PermissionRowPreviewView> preview(PreviewQuery query) {
        Long userId = query.getUserId();
        return r2dbcEntityTemplate.select(SysUserEntity.class)
                .matching(Query.query(Criteria.where("id").is(userId).and("deleteStatus").is(false)))
                .one()
                .switchIfEmpty(Mono.error(new UserNotFoundException(userId)))
                .flatMap(user -> loadUserRoles(userId).flatMap(roles -> {
                    PermissionRowPreviewView view = new PermissionRowPreviewView();
                    view.setUserId(user.getId());
                    view.setUsername(user.getUsername());
                    view.setRoles(roles.stream().map(role -> {
                        PermissionRowPreviewView.RoleItem item = new PermissionRowPreviewView.RoleItem();
                        item.setRoleId(role.getId());
                        item.setRoleCode(role.getRoleCode());
                        item.setRoleName(role.getRoleName());
                        return item;
                    }).toList());
                    boolean isAdmin = roles.stream().anyMatch(r -> ADMIN_ROLE_CODE.equals(r.getRoleCode()));
                    view.setAdmin(isAdmin);
                    if (isAdmin || roles.isEmpty()) {
                        view.setMenus(List.of());
                        view.setDataClasses(List.of());
                        return Mono.just(view);
                    }
                    List<Long> roleIds = roles.stream().map(SysRoleEntity::getId).toList();
                    Mono<List<PermissionRowEntity>> grantRows = permissionRowRepository
                            .findByRoleIdInAndDeleteStatus(roleIds, false).collectList();
                    Mono<List<PermissionScopeEntity>> scopeRows = permissionScopeRepository
                            .findByRoleIdInAndDeleteStatus(roleIds, false).collectList();
                    return Mono.zip(grantRows, scopeRows)
                            .flatMap(tuple -> Mono.zip(
                                            buildMenuItems(tuple.getT1(), query.getMenuId(), roles),
                                            buildDataClassItems(tuple.getT2(), query.getTargetClass(), roles))
                                    .map(both -> {
                                        view.setMenus(both.getT1());
                                        view.setDataClasses(both.getT2());
                                        return view;
                                    }));
                }));
    }

    private Mono<List<SysRoleEntity>> loadUserRoles(Long userId) {
        return r2dbcEntityTemplate.select(SysUserRoleEntity.class)
                .matching(Query.query(Criteria.where("userId").is(userId).and("deleteStatus").is(false)))
                .all()
                .map(SysUserRoleEntity::getRoleId)
                .distinct()
                .collectList()
                .flatMapMany(roleIds -> roleIds.isEmpty() ? Flux.empty() : sysRoleRepository.findAllById(roleIds))
                .filter(role -> !Boolean.TRUE.equals(role.getDeleteStatus()))
                .collectList();
    }

    private Mono<List<PermissionRowPreviewView.MenuItem>> buildMenuItems(List<PermissionRowEntity> rows,
                                                                         Long filterMenuId,
                                                                         List<SysRoleEntity> roles) {
        if (rows.isEmpty()) {
            return Mono.just(List.of());
        }
        Map<Long, SysRoleEntity> roleMap = roles.stream()
                .collect(Collectors.toMap(SysRoleEntity::getId, Function.identity()));
        Set<Long> refMenuIds = rows.stream().map(PermissionRowEntity::getMenuId).collect(Collectors.toSet());
        return Flux.fromIterable(refMenuIds)
                .flatMap(id -> r2dbcEntityTemplate.select(SysMenuEntity.class)
                        .matching(Query.query(Criteria.where("id").is(id).and("deleteStatus").is(false)))
                        .one())
                .collectMap(SysMenuEntity::getId, Function.identity())
                .flatMap(menuMap -> {
                    // cards come from menu rows (menuType=2); directory and button rows render none
                    Map<Long, List<PermissionRowEntity>> rowsByMenu = rows.stream()
                            .filter(r -> {
                                SysMenuEntity m = menuMap.get(r.getMenuId());
                                return m != null && Integer.valueOf(2).equals(m.getMenuType());
                            })
                            .filter(r -> filterMenuId == null || filterMenuId.equals(r.getMenuId()))
                            .collect(Collectors.groupingBy(PermissionRowEntity::getMenuId));
                    if (rowsByMenu.isEmpty()) {
                        return Mono.just(List.of());
                    }
                    // granted buttons (menuType=3) grouped under their parent menu
                    Map<Long, Set<Long>> grantedButtonIdsByParent = new HashMap<>();
                    for (PermissionRowEntity row : rows) {
                        SysMenuEntity m = menuMap.get(row.getMenuId());
                        if (m != null && Integer.valueOf(3).equals(m.getMenuType()) && m.getParentId() != null) {
                            grantedButtonIdsByParent.computeIfAbsent(m.getParentId(), k -> new HashSet<>()).add(m.getId());
                        }
                    }
                    // every button of a granted menu, for the granted flag
                    return Flux.fromIterable(rowsByMenu.keySet())
                            .flatMap(menuId -> r2dbcEntityTemplate.select(SysMenuEntity.class)
                                    .matching(Query.query(Criteria.where("parentId").is(menuId)
                                            .and("menuType").is(3).and("deleteStatus").is(false)))
                                    .all())
                            .collectList()
                            .flatMap(allButtons -> {
                                Map<Long, List<SysMenuEntity>> buttonsByParent = allButtons.stream()
                                        .collect(Collectors.groupingBy(SysMenuEntity::getParentId));
                                List<PermissionRowEntity> menuRows = rowsByMenu.values().stream()
                                        .flatMap(List::stream).toList();
                                return loadScopeNames(menuRows).flatMap(names ->
                                        Flux.fromIterable(rowsByMenu.entrySet())
                                                .concatMap(e -> buildMenuItem(e.getKey(), menuMap.get(e.getKey()),
                                                        e.getValue(), roleMap,
                                                        buttonsByParent.getOrDefault(e.getKey(), List.of()),
                                                        grantedButtonIdsByParent.getOrDefault(e.getKey(), Set.of()),
                                                        names))
                                                .collectList());
                            });
                });
    }

    private Mono<PermissionRowPreviewView.MenuItem> buildMenuItem(Long menuId, SysMenuEntity menu,
                                                                  List<PermissionRowEntity> menuRows,
                                                                  Map<Long, SysRoleEntity> roleMap,
                                                                  List<SysMenuEntity> buttons,
                                                                  Set<Long> grantedButtonIds,
                                                                  ScopeNames names) {
        PermissionRowPreviewView.MenuItem item = new PermissionRowPreviewView.MenuItem();
        item.setMenuId(menuId);
        item.setMenuName(menu != null ? menu.getName() : String.valueOf(menuId));
        item.setButtons(buttons.stream()
                .sorted(Comparator.comparing(b -> Optional.ofNullable(b.getSortOrder()).orElse(0)))
                .map(b -> {
                    PermissionRowPreviewView.ButtonItem button = new PermissionRowPreviewView.ButtonItem();
                    button.setName(b.getName());
                    button.setPermission(b.getPermission());
                    button.setGranted(grantedButtonIds.contains(b.getId()));
                    return button;
                }).toList());
        item.setRoleScopes(menuRows.stream()
                .map(row -> toRoleScope(row, roleMap, names))
                .toList());
        return rowScopeResolver.merge(menuRows).map(result -> {
            PermissionRowPreviewView.MergedScope merged = new PermissionRowPreviewView.MergedScope();
            merged.setAll(result.isAll());
            List<String> usernames = result.getVisibleUsernames() == null
                    ? List.of()
                    : result.getVisibleUsernames().stream().sorted().toList();
            merged.setVisibleUsernames(usernames);
            merged.setVisibleCount(usernames.size());
            item.setMerged(merged);
            return item;
        });
    }

    private PermissionRowPreviewView.RoleScopeItem toRoleScope(PermissionRowEntity row,
                                                               Map<Long, SysRoleEntity> roleMap,
                                                               ScopeNames names) {
        return roleScopeItem(row.getRoleId(), row.getDeptIds(), row.getDeptTreeIds(),
                row.getPostIds(), row.getUserIds(), null, roleMap, names);
    }

    private PermissionRowPreviewView.RoleScopeItem roleScopeItem(Long roleId,
                                                                 String deptIdsJson, String deptTreeIdsJson,
                                                                 String postIdsJson, String userIdsJson,
                                                                 String roleIdsJson,
                                                                 Map<Long, SysRoleEntity> roleMap,
                                                                 ScopeNames names) {
        List<Long> deptIds = readIds(deptIdsJson);
        List<Long> deptTreeIds = readIds(deptTreeIdsJson);
        List<Long> postIds = readIds(postIdsJson);
        List<Long> userIds = readIds(userIdsJson);
        List<Long> roleIds = readIds(roleIdsJson);
        PermissionRowPreviewView.RoleScopeItem item = new PermissionRowPreviewView.RoleScopeItem();
        item.setRoleId(roleId);
        SysRoleEntity role = roleMap.get(roleId);
        item.setRoleName(role != null ? role.getRoleName() : String.valueOf(roleId));
        item.setAll(deptIds.isEmpty() && deptTreeIds.isEmpty() && postIds.isEmpty() && userIds.isEmpty()
                && roleIds.isEmpty());
        item.setDeptNames(deptIds.stream().map(id -> names.deptNames().getOrDefault(id, String.valueOf(id))).toList());
        item.setDeptTreeNames(deptTreeIds.stream().map(id -> names.deptNames().getOrDefault(id, String.valueOf(id))).toList());
        item.setPostNames(postIds.stream().map(id -> names.postNames().getOrDefault(id, String.valueOf(id))).toList());
        item.setUsernames(userIds.stream().map(id -> names.usernames().getOrDefault(id, String.valueOf(id))).toList());
        item.setRoleNames(roleIds.stream().map(id -> names.roleNames().getOrDefault(id, String.valueOf(id))).toList());
        return item;
    }

    private Mono<List<PermissionRowPreviewView.DataClassItem>> buildDataClassItems(List<PermissionScopeEntity> scopes,
                                                                                   String filterTargetClass,
                                                                                   List<SysRoleEntity> roles) {
        if (scopes.isEmpty()) {
            return Mono.just(List.of());
        }
        String filter = filterTargetClass == null || filterTargetClass.isBlank()
                ? null : filterTargetClass.trim();
        Map<String, List<PermissionScopeEntity>> byClass = scopes.stream()
                .filter(s -> s.getTargetClass() != null)
                .filter(s -> filter == null || filter.equals(s.getTargetClass()))
                .collect(Collectors.groupingBy(PermissionScopeEntity::getTargetClass, TreeMap::new,
                        Collectors.toList()));
        if (byClass.isEmpty()) {
            return Mono.just(List.of());
        }
        Map<Long, SysRoleEntity> roleMap = roles.stream()
                .collect(Collectors.toMap(SysRoleEntity::getId, Function.identity()));
        Set<Long> deptIds = new HashSet<>();
        Set<Long> postIds = new HashSet<>();
        Set<Long> userIds = new HashSet<>();
        Set<Long> scopeRoleIds = new HashSet<>();
        for (PermissionScopeEntity scope : byClass.values().stream().flatMap(List::stream).toList()) {
            deptIds.addAll(readIds(scope.getDeptIds()));
            deptIds.addAll(readIds(scope.getDeptTreeIds()));
            postIds.addAll(readIds(scope.getPostIds()));
            userIds.addAll(readIds(scope.getUserIds()));
            scopeRoleIds.addAll(readIds(scope.getRoleIds()));
        }
        return loadNames(deptIds, postIds, userIds, scopeRoleIds).flatMap(names ->
                Flux.fromIterable(byClass.entrySet())
                        .concatMap(entry -> buildDataClassItem(entry.getKey(), entry.getValue(), roleMap, names))
                        .collectList());
    }

    private Mono<PermissionRowPreviewView.DataClassItem> buildDataClassItem(String targetClass,
                                                                            List<PermissionScopeEntity> rows,
                                                                            Map<Long, SysRoleEntity> roleMap,
                                                                            ScopeNames names) {
        PermissionRowPreviewView.DataClassItem item = new PermissionRowPreviewView.DataClassItem();
        item.setTargetClass(targetClass);
        Optional<ScannedClass> scanned = scanBaseline.scanned(targetClass);
        item.setKnown(scanned.isPresent());
        item.setSimpleName(scanned.map(ScannedClass::simpleName)
                .orElseGet(() -> {
                    int last = targetClass.lastIndexOf('.');
                    return last < 0 ? targetClass : targetClass.substring(last + 1);
                }));
        item.setRoleScopes(rows.stream()
                .map(row -> roleScopeItem(row.getRoleId(), row.getDeptIds(), row.getDeptTreeIds(),
                        row.getPostIds(), row.getUserIds(), row.getRoleIds(), roleMap, names))
                .toList());
        return rowScopeResolver.mergeScopes(rows).map(result -> {
            PermissionRowPreviewView.MergedScope merged = new PermissionRowPreviewView.MergedScope();
            merged.setAll(result.isAll());
            List<String> usernames = result.getVisibleUsernames() == null
                    ? List.of()
                    : result.getVisibleUsernames().stream().sorted().toList();
            merged.setVisibleUsernames(usernames);
            merged.setVisibleCount(usernames.size());
            item.setMerged(merged);
            return item;
        });
    }

    /**
     * Scope ids to names, one query per id: Criteria#in is broken in asyncer-r2dbc-mysql.
     */
    private Mono<ScopeNames> loadScopeNames(List<PermissionRowEntity> rows) {
        Set<Long> deptIds = new HashSet<>();
        Set<Long> postIds = new HashSet<>();
        Set<Long> userIds = new HashSet<>();
        for (PermissionRowEntity row : rows) {
            deptIds.addAll(readIds(row.getDeptIds()));
            deptIds.addAll(readIds(row.getDeptTreeIds()));
            postIds.addAll(readIds(row.getPostIds()));
            userIds.addAll(readIds(row.getUserIds()));
        }
        return loadNames(deptIds, postIds, userIds, Set.of());
    }

    private Mono<ScopeNames> loadNames(Set<Long> deptIds, Set<Long> postIds, Set<Long> userIds, Set<Long> roleIds) {
        Mono<Map<Long, String>> deptNames = Flux.fromIterable(deptIds)
                .flatMap(id -> r2dbcEntityTemplate.select(SysDeptEntity.class)
                        .matching(Query.query(Criteria.where("id").is(id))).one())
                .collectMap(SysDeptEntity::getId, SysDeptEntity::getDeptName);
        Mono<Map<Long, String>> postNames = Flux.fromIterable(postIds)
                .flatMap(id -> r2dbcEntityTemplate.select(SysPostEntity.class)
                        .matching(Query.query(Criteria.where("id").is(id))).one())
                .collectMap(SysPostEntity::getId, SysPostEntity::getPostName);
        Mono<Map<Long, String>> usernames = Flux.fromIterable(userIds)
                .flatMap(id -> r2dbcEntityTemplate.select(SysUserEntity.class)
                        .matching(Query.query(Criteria.where("id").is(id))).one())
                .collectMap(SysUserEntity::getId, SysUserEntity::getUsername);
        Mono<Map<Long, String>> roleNames = Flux.fromIterable(roleIds)
                .flatMap(id -> r2dbcEntityTemplate.select(SysRoleEntity.class)
                        .matching(Query.query(Criteria.where("id").is(id))).one())
                .collectMap(SysRoleEntity::getId, SysRoleEntity::getRoleName);
        return Mono.zip(deptNames, postNames, usernames, roleNames)
                .map(tuple -> new ScopeNames(tuple.getT1(), tuple.getT2(), tuple.getT3(), tuple.getT4()));
    }

    private record ScopeNames(Map<Long, String> deptNames, Map<Long, String> postNames, Map<Long, String> usernames,
                              Map<Long, String> roleNames) {
    }

    public Mono<PageResponse<PermissionRowView>> index(PermissionRowPageQuery query) {
        Criteria criteria = Criteria.where("delete_status").is(false);
        if (query.getMenuId() != null) {
            criteria = criteria.and(Criteria.where("menu_id").is(query.getMenuId()));
        }
        if (query.getRoleId() != null) {
            criteria = criteria.and(Criteria.where("role_id").is(query.getRoleId()));
        }
        if (query.getDeptIds() != null && !query.getDeptIds().isEmpty()) {
            criteria = criteria.and(Criteria.where("dept_ids").is(query.getDeptIds()));
        }
        if (query.getPostIds() != null && !query.getPostIds().isEmpty()) {
            criteria = criteria.and(Criteria.where("post_ids").is(query.getPostIds()));
        }
        if (query.getDeptTreeIds() != null && !query.getDeptTreeIds().isEmpty()) {
            criteria = criteria.and(Criteria.where("dept_tree_ids").is(query.getDeptTreeIds()));
        }
        if (query.getUserIds() != null && !query.getUserIds().isEmpty()) {
            criteria = criteria.and(Criteria.where("user_ids").is(query.getUserIds()));
        }
        Query qry = Query.query(criteria)
                .limit(query.getPageSize())
                .offset((long) (query.getPageNum() - 1) * query.getPageSize());
        Mono<List<PermissionRowView>> list = r2dbcEntityTemplate.select(PermissionRowEntity.class).matching(qry).all().collectList().map(mapStruct::toViews);
        Mono<Long> count = r2dbcEntityTemplate.count(Query.query(criteria), PermissionRowEntity.class);
        return Mono.zip(list, count).map(tuple -> new PageResponse<>(tuple.getT1(), tuple.getT2(), query.getPageNum(), query.getPageSize()));
    }

    public Mono<PageResponse<PermissionRowView>> recycle(PermissionRowPageQuery query) {
        Criteria criteria = Criteria.where("delete_status").is(true);
        if (query.getMenuId() != null) {
            criteria = criteria.and(Criteria.where("menu_id").is(query.getMenuId()));
        }
        if (query.getRoleId() != null) {
            criteria = criteria.and(Criteria.where("role_id").is(query.getRoleId()));
        }
        if (query.getDeptIds() != null && !query.getDeptIds().isEmpty()) {
            criteria = criteria.and(Criteria.where("dept_ids").is(query.getDeptIds()));
        }
        if (query.getPostIds() != null && !query.getPostIds().isEmpty()) {
            criteria = criteria.and(Criteria.where("post_ids").is(query.getPostIds()));
        }
        if (query.getDeptTreeIds() != null && !query.getDeptTreeIds().isEmpty()) {
            criteria = criteria.and(Criteria.where("dept_tree_ids").is(query.getDeptTreeIds()));
        }
        if (query.getUserIds() != null && !query.getUserIds().isEmpty()) {
            criteria = criteria.and(Criteria.where("user_ids").is(query.getUserIds()));
        }
        Query qry = Query.query(criteria)
                .limit(query.getPageSize())
                .offset((long) (query.getPageNum() - 1) * query.getPageSize());
        Mono<List<PermissionRowView>> list = r2dbcEntityTemplate.select(PermissionRowEntity.class).matching(qry).all().collectList().map(mapStruct::toViews);
        Mono<Long> count = r2dbcEntityTemplate.count(Query.query(criteria), PermissionRowEntity.class);
        return Mono.zip(list, count).map(tuple -> new PageResponse<>(tuple.getT1(), tuple.getT2(), query.getPageNum(), query.getPageSize()));
    }
}
