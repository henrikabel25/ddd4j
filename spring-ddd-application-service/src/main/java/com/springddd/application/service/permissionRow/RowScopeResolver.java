package com.springddd.application.service.permissionRow;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.springddd.domain.auth.AuthUser;
import com.springddd.domain.auth.ReactiveSecurityUtils;
import com.springddd.infrastructure.cache.util.ReactiveRedisCacheHelper;
import com.springddd.infrastructure.persistence.entity.PermissionRowEntity;
import com.springddd.infrastructure.persistence.entity.SysDeptEntity;
import com.springddd.infrastructure.persistence.entity.SysUserEntity;
import com.springddd.infrastructure.persistence.entity.SysUserPostEntity;
import com.springddd.infrastructure.persistence.r2dbc.PermissionRowRepository;
import com.springddd.infrastructure.persistence.r2dbc.SysRoleRepository;
import lombok.RequiredArgsConstructor;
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
 * 行级范围解析（Permission 上下文 OHS）：给定 (用户, menuId) 解析有效数据范围。
 * 规则：ADMIN 角色不限制；无任何授权行 = fail-closed 空结果；任一行四列全空 = ALL；
 * 否则四维度并集展开为可见用户名集合（deptIds / deptTreeIds 递归子部门 / postIds 不含子岗位 / userIds）。
 * 结果缓存 key：row:scope:{userId}:{menuId}（授权保存时已统一失效 row:scope:*）。
 */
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

    private final ReactiveRedisCacheHelper reactiveRedisCacheHelper;

    private final ObjectMapper objectMapper;

    /**
     * 解析当前登录用户在指定菜单的有效范围（带缓存）。
     */
    public Mono<RowScopeResult> resolve(Long menuId) {
        return ReactiveSecurityUtils.getCurrentUser()
                .flatMap(authUser -> resolve(authUser, menuId))
                .defaultIfEmpty(RowScopeResult.empty());
    }

    /**
     * 解析指定用户在指定菜单的有效范围（带缓存，供生效预览复用）。
     */
    public Mono<RowScopeResult> resolve(AuthUser authUser, Long menuId) {
        String key = CACHE_KEY_PREFIX + authUser.getUserId().value() + ":" + menuId;
        return reactiveRedisCacheHelper.getOrLoad(key, RowScopeResult.class, CACHE_TTL,
                () -> doResolve(authUser, menuId));
    }

    private Mono<RowScopeResult> doResolve(AuthUser authUser, Long menuId) {
        List<String> roleCodes = authUser.getRoles();
        if (roleCodes != null && roleCodes.contains(ADMIN_ROLE_CODE)) {
            return Mono.just(RowScopeResult.all());
        }
        if (menuId == null || roleCodes == null || roleCodes.isEmpty()) {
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
                    return permissionRowRepository
                            .findByRoleIdInAndMenuIdAndDeleteStatus(roleIds, menuId, false)
                            .collectList()
                            .flatMap(this::merge);
                });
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
        return expandToUsernames(deptIds, deptTreeIds, postIds, userIds)
                .map(RowScopeResult::of);
    }

    /**
     * 四维度目标集合并集展开为可见用户名集合。
     * deptIds→这些部门的用户；deptTreeIds→这些部门及递归子部门的用户；
     * postIds→任职这些岗位的用户（不含子岗位）；userIds→直接指定。
     */
    public Mono<Set<String>> expandToUsernames(Collection<Long> deptIds, Collection<Long> deptTreeIds,
                                               Collection<Long> postIds, Collection<Long> userIds) {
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
        return Mono.zip(deptUsernames, postUsernames, directUsernames)
                .map(tuple -> {
                    Set<String> union = new HashSet<>(tuple.getT1());
                    union.addAll(tuple.getT2());
                    union.addAll(tuple.getT3());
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
