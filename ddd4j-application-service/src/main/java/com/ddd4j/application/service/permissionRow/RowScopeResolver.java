package com.ddd4j.application.service.permissionRow;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ddd4j.application.service.permissionMenu.MenuScopeValidator;
import com.ddd4j.domain.auth.AuthUser;
import com.ddd4j.domain.auth.ReactiveSecurityUtils;
import com.ddd4j.infrastructure.cache.util.ReactiveRedisCacheHelper;
import com.ddd4j.infrastructure.persistence.entity.PermissionRowEntity;
import com.ddd4j.infrastructure.persistence.entity.PermissionScopeEntity;
import com.ddd4j.infrastructure.persistence.entity.SysDeptEntity;
import com.ddd4j.infrastructure.persistence.entity.SysUserEntity;
import com.ddd4j.infrastructure.persistence.entity.SysUserPostEntity;
import com.ddd4j.infrastructure.persistence.entity.SysUserRoleEntity;
import com.ddd4j.infrastructure.persistence.r2dbc.PermissionRowRepository;
import com.ddd4j.infrastructure.persistence.r2dbc.PermissionScopeRepository;
import com.ddd4j.infrastructure.persistence.r2dbc.SysRoleRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.r2dbc.core.R2dbcEntityTemplate;
import org.springframework.data.relational.core.query.Criteria;
import org.springframework.data.relational.core.query.Query;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.time.Duration;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 行级范围解析（Permission 上下文 OHS）：给定 (用户, 数据类) 解析有效数据范围。
 * 规则（N28）：ADMIN 角色不限制；本数据类<b>无 permission_scope 行 = 不限制（ALL）</b>；
 * 任一行四列全空 = ALL；否则四维度并集展开为可见用户名集合
 * （deptIds / deptTreeIds 递归子部门 / postIds 不含子岗位 / userIds）。
 * 结果缓存 key：row:scope:{userId}:{targetClass}（授权保存时已统一失效 row:scope:*）。
 * <p>「能不能进菜单」仍由 permission_row 承担（无授权行 → 403），与本类的「进来后能看哪些行」两件事：
 * 把 fail-closed 搬进数据范围会让只带菜单授权的角色在上线当天列表全空。
 * 合并/展开/create_by 口径（{@link #merge}、{@link #expandToUsernames}、
 * {@link #createByInCriteria}）一律未改（需求 §10.3 红线）。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RowScopeResolver {

    public static final String CACHE_KEY_PREFIX = "row:scope:";

    private static final String ADMIN_ROLE_CODE = "ADMIN";

    private static final Duration CACHE_TTL = Duration.ofMinutes(30);

    private static final TypeReference<List<Long>> LONG_LIST = new TypeReference<>() {
    };

    private final R2dbcEntityTemplate r2dbcEntityTemplate;

    private final SysRoleRepository sysRoleRepository;

    private final PermissionRowRepository permissionRowRepository;

    private final PermissionScopeRepository permissionScopeRepository;

    private final ReactiveRedisCacheHelper reactiveRedisCacheHelper;

    private final ObjectMapper objectMapper;

    private final MenuScopeValidator menuScopeValidator;

    /**
     * 解析当前登录用户在指定数据类的有效范围（带缓存）。
     * <p>入口挂菜单归属校验（D7，补 20260723 决策 9 的漏实现）：经 {@code resolve(AuthUser, String)} 落地。
     */
    public Mono<RowScopeResult> resolve(String targetClass) {
        return ReactiveSecurityUtils.getCurrentUser()
                .flatMap(authUser -> resolve(authUser, targetClass))
                .defaultIfEmpty(RowScopeResult.empty());
    }

    /**
     * 解析指定用户在指定数据类的有效范围（带缓存，供生效预览复用）。
     * <p><b>菜单归属校验（D7）</b>：由调用方在调用本方法前自行判断（{@code MenuScopeValidator.validate(menuId)}），
     * 本方法只负责按 {@code targetClass} 取数据范围。
     * <p>targetClass 缺失是坐标缺陷（调用方传错），与「合法坐标上没配过范围」区分开：前者 WARN + 空结果，后者按 N28 = ALL。
     * <p>ADMIN 豁免沿用 {@link #doResolve} 首行口径（常量与表达式逐字符相同，V25"豁免不变"）：
     * ADMIN 不进门禁，仍按 targetClass 无关地返回 ALL。
     */
    public Mono<RowScopeResult> resolve(AuthUser authUser, String targetClass) {
        List<String> roleCodes = authUser.getRoles();
        if (roleCodes != null && roleCodes.contains(ADMIN_ROLE_CODE)) {
            return loadCached(authUser, targetClass);
        }
        if (targetClass == null || targetClass.isBlank()) {
            log.warn("行范围解析：targetClass 缺失，返回空结果");
            return Mono.just(RowScopeResult.empty());
        }
        return loadCached(authUser, targetClass);
    }

    /**
     * 缓存读取（原 {@code resolve(AuthUser, Long)} 的方法体，键格式与 TTL 一字未改）。
     */
    private Mono<RowScopeResult> loadCached(AuthUser authUser, String targetClass) {
        String key = CACHE_KEY_PREFIX + authUser.getUserId().value() + ":" + targetClass;
        return reactiveRedisCacheHelper.getOrLoad(key, RowScopeResult.class, CACHE_TTL,
                () -> doResolve(authUser, targetClass));
    }

    private Mono<RowScopeResult> doResolve(AuthUser authUser, String targetClass) {
        List<String> roleCodes = authUser.getRoles();
        if (roleCodes != null && roleCodes.contains(ADMIN_ROLE_CODE)) {
            return Mono.just(RowScopeResult.all());
        }
        if (targetClass == null || roleCodes == null || roleCodes.isEmpty()) {
            return Mono.just(RowScopeResult.empty());
        }
        return Flux.fromIterable(roleCodes)
                .flatMap(sysRoleRepository::findByRoleCodeAndDeleteStatusFalse)
                .collectList()
                .flatMap(roles -> {
                    if (roles.isEmpty()) {
                        return Mono.just(RowScopeResult.empty());
                    }
                    List<Long> roleIds = roles.stream().map(r -> r.getId()).toList();
                    return permissionScopeRepository
                            .findByRoleIdInAndTargetClassAndDeleteStatus(roleIds, targetClass, false)
                            .collectList()
                            .flatMap(this::mergeScopes);
                });
    }

    /**
     * 合并多条 permission_scope 行：无行 = 不限制（N28，"没配过 = 全部可见"）；
     * 任一行四列全空 = ALL；否则四维度并集展开。
     * 字段格式与 PermissionRowEntity 完全一致（都是 JSON 数组字符串），复用 parseIds() 与 expandToUsernames()。
     */
    public Mono<RowScopeResult> mergeScopes(List<PermissionScopeEntity> scopes) {
        if (scopes == null || scopes.isEmpty()) {
            return Mono.just(RowScopeResult.all());
        }
        Set<Long> deptIds = new HashSet<>();
        Set<Long> deptTreeIds = new HashSet<>();
        Set<Long> postIds = new HashSet<>();
        Set<Long> userIds = new HashSet<>();
        Set<Long> roleIds = new HashSet<>();
        for (PermissionScopeEntity scope : scopes) {
            List<Long> rowDeptIds = parseIds(scope.getDeptIds());
            List<Long> rowDeptTreeIds = parseIds(scope.getDeptTreeIds());
            List<Long> rowPostIds = parseIds(scope.getPostIds());
            List<Long> rowUserIds = parseIds(scope.getUserIds());
            List<Long> rowRoleIds = parseIds(scope.getRoleIds());
            if (rowDeptIds.isEmpty() && rowDeptTreeIds.isEmpty() && rowPostIds.isEmpty()
                    && rowUserIds.isEmpty() && rowRoleIds.isEmpty()) {
                return Mono.just(RowScopeResult.all());
            }
            deptIds.addAll(rowDeptIds);
            deptTreeIds.addAll(rowDeptTreeIds);
            postIds.addAll(rowPostIds);
            userIds.addAll(rowUserIds);
            roleIds.addAll(rowRoleIds);
        }
        return expandToUsernames(deptIds, deptTreeIds, postIds, userIds, roleIds)
                .map(RowScopeResult::of);
    }

    /**
     * 合并多条授权行：无行 = fail-closed 空结果；任一行四列全空 = ALL；否则四维度并集展开。
     * 供生效预览复用（预览可按角色分组拿到行后调用本方法得到合并结果）。
     */
    public Mono<RowScopeResult> merge(List<PermissionRowEntity> rows) {
        if (rows == null || rows.isEmpty()) {
            return Mono.just(RowScopeResult.empty());
        }
        Set<Long> deptIds = new HashSet<>();
        Set<Long> deptTreeIds = new HashSet<>();
        Set<Long> postIds = new HashSet<>();
        Set<Long> userIds = new HashSet<>();
        for (PermissionRowEntity row : rows) {
            List<Long> rowDeptIds = parseIds(row.getDeptIds());
            List<Long> rowDeptTreeIds = parseIds(row.getDeptTreeIds());
            List<Long> rowPostIds = parseIds(row.getPostIds());
            List<Long> rowUserIds = parseIds(row.getUserIds());
            if (rowDeptIds.isEmpty() && rowDeptTreeIds.isEmpty() && rowPostIds.isEmpty() && rowUserIds.isEmpty()) {
                return Mono.just(RowScopeResult.all());
            }
            deptIds.addAll(rowDeptIds);
            deptTreeIds.addAll(rowDeptTreeIds);
            postIds.addAll(rowPostIds);
            userIds.addAll(rowUserIds);
        }
        return expandToUsernames(deptIds, deptTreeIds, postIds, userIds, Set.of())
                .map(RowScopeResult::of);
    }

    /**
     * Expand the five dimensions into the union of visible usernames.
     * Roles resolve through sys_user_role, posts through sys_user_post.
     */
    public Mono<Set<String>> expandToUsernames(Collection<Long> deptIds, Collection<Long> deptTreeIds,
                                               Collection<Long> postIds, Collection<Long> userIds,
                                               Collection<Long> roleIds) {
        Set<Long> effectiveDeptIds = new HashSet<>(deptIds == null ? Set.of() : deptIds);
        Mono<Set<Long>> deptIdsMono = (deptTreeIds == null || deptTreeIds.isEmpty())
                ? Mono.just(effectiveDeptIds)
                : findAllDepts().map(allDepts -> {
                    for (Long rootId : deptTreeIds) {
                        effectiveDeptIds.add(rootId);
                        effectiveDeptIds.addAll(findChildrenDeptIds(rootId, allDepts));
                    }
                    return effectiveDeptIds;
                });
        Mono<Set<String>> deptUsernames = deptIdsMono.flatMap(this::findUsernamesByDeptIds);
        Mono<Set<String>> postUsernames = findUserIdsByPostIds(postIds == null ? Set.of() : postIds)
                .flatMap(this::findUsernamesByIds);
        Mono<Set<String>> directUsernames = findUsernamesByIds(userIds == null ? Set.of() : userIds);
        Mono<Set<String>> roleUsernames = findUserIdsByRoleIds(roleIds == null ? Set.of() : roleIds)
                .flatMap(this::findUsernamesByIds);
        return Mono.zip(deptUsernames, postUsernames, directUsernames, roleUsernames)
                .map(tuple -> {
                    Set<String> union = new HashSet<>(tuple.getT1());
                    union.addAll(tuple.getT2());
                    union.addAll(tuple.getT3());
                    union.addAll(tuple.getT4());
                    return union;
                });
    }

    /**
     * 解析授权行 JSON 目标列（NULL/空白 = 空集合）。
     */
    public List<Long> parseIds(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return objectMapper.readValue(json, LONG_LIST);
        } catch (JsonProcessingException ex) {
            throw new RuntimeException("Failed to read permission row scope config", ex);
        }
    }

    private Mono<Set<String>> findUsernamesByDeptIds(Set<Long> deptIds) {
        if (deptIds.isEmpty()) {
            return Mono.just(Collections.emptySet());
        }
        return Flux.fromIterable(deptIds)
                .flatMap(deptId -> r2dbcEntityTemplate.select(SysUserEntity.class)
                        .matching(Query.query(Criteria.where("deptId").is(deptId).and("deleteStatus").is(false)))
                        .all())
                .map(SysUserEntity::getUsername)
                .collect(Collectors.toSet());
    }

    private Mono<Set<Long>> findUserIdsByPostIds(Collection<Long> postIds) {
        if (postIds.isEmpty()) {
            return Mono.just(Collections.emptySet());
        }
        return Flux.fromIterable(postIds)
                .flatMap(postId -> r2dbcEntityTemplate.select(SysUserPostEntity.class)
                        .matching(Query.query(Criteria.where("postId").is(postId).and("deleteStatus").is(false)))
                        .all())
                .map(SysUserPostEntity::getUserId)
                .collect(Collectors.toSet());
    }

    private Mono<Set<Long>> findUserIdsByRoleIds(Collection<Long> roleIds) {
        if (roleIds.isEmpty()) {
            return Mono.just(Collections.emptySet());
        }
        return Flux.fromIterable(roleIds)
                .flatMap(roleId -> r2dbcEntityTemplate.select(SysUserRoleEntity.class)
                        .matching(Query.query(Criteria.where("roleId").is(roleId).and("deleteStatus").is(false)))
                        .all())
                .map(SysUserRoleEntity::getUserId)
                .collect(Collectors.toSet());
    }

    private Mono<Set<String>> findUsernamesByIds(Collection<Long> userIds) {
        if (userIds.isEmpty()) {
            return Mono.just(Collections.emptySet());
        }
        return Flux.fromIterable(userIds)
                .flatMap(userId -> r2dbcEntityTemplate.select(SysUserEntity.class)
                        .matching(Query.query(Criteria.where("id").is(userId).and("deleteStatus").is(false)))
                        .all())
                .map(SysUserEntity::getUsername)
                .collect(Collectors.toSet());
    }

    private Mono<List<SysDeptEntity>> findAllDepts() {
        return r2dbcEntityTemplate.select(SysDeptEntity.class)
                .matching(Query.query(Criteria.where("deleteStatus").is(false)))
                .all()
                .collectList();
    }

    private Set<Long> findChildrenDeptIds(Long parentId, List<SysDeptEntity> allDepts) {
        Set<Long> result = new HashSet<>();
        for (SysDeptEntity dept : allDepts) {
            if (parentId.equals(dept.getParentId())) {
                result.add(dept.getId());
                result.addAll(findChildrenDeptIds(dept.getId(), allDepts));
            }
        }
        return result;
    }

    /**
     * Work around asyncer-r2dbc-mysql incorrectly using executeMany for Criteria#in(Collection).
     * Converts a set of usernames into an OR-chained Criteria (field = u1 OR field = u2 ...).
     * An empty set returns field IS NULL to match no records (fail-closed);
     * note Criteria#is(null) throws "Value must not be null", so use isNull() instead.
     */
    public static Criteria createByInCriteria(String field, Set<String> usernames) {
        if (usernames == null || usernames.isEmpty()) {
            return Criteria.where(field).isNull();
        }
        Iterator<String> iterator = usernames.iterator();
        Criteria criteria = Criteria.where(field).is(iterator.next());
        while (iterator.hasNext()) {
            criteria = criteria.or(field).is(iterator.next());
        }
        return criteria;
    }
}
