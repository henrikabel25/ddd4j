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
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.MessageSource;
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
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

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

    @Autowired(required = false)
    private MessageSource messageSource;

    public Mono<RowScopeResult> resolve(String targetClass) {
        return ReactiveSecurityUtils.getCurrentUser()
                .flatMap(authUser -> resolve(authUser, targetClass))
                .defaultIfEmpty(RowScopeResult.empty());
    }

    public Mono<RowScopeResult> resolve(AuthUser authUser, String targetClass) {
        List<String> roleCodes = authUser.getRoles();
        if (roleCodes != null && roleCodes.contains(ADMIN_ROLE_CODE)) {
            return loadCached(authUser, targetClass);
        }
        if (targetClass == null || targetClass.isBlank()) {
            log.warn(message("log.permissionRow.scope.targetClassMissing"));
            return Mono.just(RowScopeResult.empty());
        }
        return loadCached(authUser, targetClass);
    }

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
     * Merges grant rows: none = fail-closed empty, a row with all four columns empty = ALL,
     * anything else is the union of the four dimensions.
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
     * Parses a JSON target column (NULL or blank = empty set).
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

    private String message(String key, Object... args) {
        if (messageSource == null) {
            return key;
        }
        return messageSource.getMessage(key, args, (Locale) null);
    }
}
