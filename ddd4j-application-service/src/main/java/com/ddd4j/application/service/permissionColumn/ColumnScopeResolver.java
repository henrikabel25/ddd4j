package com.ddd4j.application.service.permissionColumn;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ddd4j.application.service.common.WriteLookupQuerySupport;
import com.ddd4j.domain.auth.ReactiveSecurityUtils;
import com.ddd4j.domain.datasource.DataSourceRoute;
import com.ddd4j.domain.permissionColumn.ColumnRuleAction;
import com.ddd4j.domain.permissionColumn.PermissionColumnRuleBasicInfo;
import com.ddd4j.domain.permissionColumn.PermissionColumnRuleDomain;
import com.ddd4j.domain.permissionColumn.PermissionColumnRuleDomainRepository;
import com.ddd4j.domain.role.SysRoleDomain;
import com.ddd4j.domain.role.SysRoleDomainRepository;
import com.ddd4j.domain.user.SysUserDomain;
import com.ddd4j.domain.user.SysUserDomainRepository;
import com.ddd4j.domain.user.SysUserPostDomain;
import com.ddd4j.domain.user.SysUserPostDomainRepository;
import com.ddd4j.domain.user.SysUserRoleDomain;
import com.ddd4j.domain.user.SysUserRoleDomainRepository;
import com.ddd4j.domain.user.UserId;
import com.ddd4j.domain.user.exception.UserNotFoundException;
import com.ddd4j.infrastructure.cache.util.ReactiveRedisCacheHelper;
import com.ddd4j.infrastructure.persistence.entity.PermissionColumnRuleEntity;
import com.ddd4j.infrastructure.persistence.entity.SysDeptEntity;
import com.ddd4j.infrastructure.persistence.entity.SysMenuEntity;
import com.ddd4j.infrastructure.persistence.entity.SysRoleEntity;
import com.ddd4j.infrastructure.persistence.entity.SysUserEntity;
import com.ddd4j.infrastructure.persistence.entity.SysUserPostEntity;
import com.ddd4j.infrastructure.persistence.entity.SysUserRoleEntity;
import com.ddd4j.infrastructure.persistence.r2dbc.PermissionColumnRuleRepository;
import com.ddd4j.infrastructure.persistence.r2dbc.SysRoleRepository;
import lombok.Data;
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
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class ColumnScopeResolver {

    public static final String CACHE_KEY_PREFIX = "col:scope:";

    private static final String ADMIN_ROLE_CODE = "ADMIN";

    private static final Duration CACHE_TTL = Duration.ofMinutes(30);

    private static final TypeReference<List<Long>> LONG_LIST = new TypeReference<>() {
    };

    private static final TypeReference<List<FieldRule>> FIELD_RULE_LIST = new TypeReference<>() {
    };

    private static final TypeReference<List<String>> STRING_LIST = new TypeReference<>() {
    };

    private final R2dbcEntityTemplate r2dbcEntityTemplate;

    private final SysRoleRepository sysRoleRepository;

    private final PermissionColumnRuleRepository permissionColumnRuleRepository;

    private final ReactiveRedisCacheHelper reactiveRedisCacheHelper;

    private final ObjectMapper objectMapper;

    @Autowired(required = false)
    private MessageSource messageSource;

    @Autowired(required = false)
    private SysUserDomainRepository sysUserDomainRepository;

    @Autowired(required = false)
    private SysUserRoleDomainRepository sysUserRoleDomainRepository;

    @Autowired(required = false)
    private SysUserPostDomainRepository sysUserPostDomainRepository;

    @Autowired(required = false)
    private SysRoleDomainRepository sysRoleDomainRepository;

    @Autowired(required = false)
    private PermissionColumnRuleDomainRepository permissionColumnRuleDomainRepository;

    @Autowired(required = false)
    private WriteLookupQuerySupport writeLookupQuerySupport;

    public record UserSubjects(Long userId, String username, List<Long> roleIds, List<String> roleCodes,
                               Long deptId, List<Long> deptAncestorIds, List<Long> postIds, boolean admin) {

        public List<Long> deptAncestorIds() {
            return deptAncestorIds == null ? List.of() : deptAncestorIds;
        }
    }

    public record ParsedRule(Long id, Long menuId, List<Long> roleIds, List<Long> deptIds,
                             List<Long> deptTreeIds, List<Long> postIds, List<Long> userIds,
                             List<FieldRule> fieldRules) {

        public List<Long> deptTreeIds() {
            return deptTreeIds == null ? List.of() : deptTreeIds;
        }
    }

    public record FieldRule(String key, String label) {

        public FieldRule {
            if (key == null || key.isBlank()) {
                throw new IllegalArgumentException("field rule key cannot be blank");
            }
            if (label == null || label.isBlank()) {
                label = key;
            }
        }
    }

    public Mono<UserSubjects> loadSubjects(Long userId) {
        return Mono.deferContextual(context -> DataSourceRoute.isWrite(context)
                ? loadSubjectsFromEvents(userId)
                : loadSubjectsFromRead(userId));
    }

    private Mono<UserSubjects> loadSubjectsFromRead(Long userId) {
        Mono<SysUserEntity> userMono = r2dbcEntityTemplate.select(SysUserEntity.class)
                .matching(Query.query(Criteria.where("id").is(userId).and("deleteStatus").is(false)))
                .one()
                .switchIfEmpty(Mono.error(new UserNotFoundException(userId)));
        Mono<List<SysRoleEntity>> rolesMono = r2dbcEntityTemplate.select(SysUserRoleEntity.class)
                .matching(Query.query(Criteria.where("userId").is(userId).and("deleteStatus").is(false)))
                .all()
                .map(SysUserRoleEntity::getRoleId)
                .distinct()
                .collectList()
                .flatMapMany(roleIds -> roleIds.isEmpty() ? Flux.empty() : sysRoleRepository.findAllById(roleIds))
                .filter(role -> !Boolean.TRUE.equals(role.getDeleteStatus()))
                .collectList();
        Mono<List<Long>> postIdsMono = r2dbcEntityTemplate.select(SysUserPostEntity.class)
                .matching(Query.query(Criteria.where("userId").is(userId).and("deleteStatus").is(false)))
                .all()
                .map(SysUserPostEntity::getPostId)
                .distinct()
                .collectList();
        Mono<Map<Long, Long>> deptParentMono = r2dbcEntityTemplate.select(SysDeptEntity.class)
                .matching(Query.query(Criteria.where("deleteStatus").is(false)))
                .all()
                .collectMap(SysDeptEntity::getId, dept -> dept.getParentId() == null ? 0L : dept.getParentId());
        return Mono.zip(userMono, rolesMono, postIdsMono, deptParentMono)
                .map(tuple -> {
                    List<String> roleCodes = tuple.getT2().stream().map(SysRoleEntity::getRoleCode).toList();
                    List<Long> roleIds = tuple.getT2().stream().map(SysRoleEntity::getId).toList();
                    Long deptId = tuple.getT1().getDeptId();
                    return new UserSubjects(userId, tuple.getT1().getUsername(), roleIds, roleCodes, deptId,
                            deptAncestorChain(deptId, tuple.getT4()), tuple.getT3(),
                            roleCodes.contains(ADMIN_ROLE_CODE));
                });
    }

    private Mono<UserSubjects> loadSubjectsFromEvents(Long userId) {
        if (sysUserDomainRepository == null || sysUserRoleDomainRepository == null
                || sysUserPostDomainRepository == null || sysRoleDomainRepository == null
                || writeLookupQuerySupport == null) {
            return Mono.error(new IllegalStateException("Column scope event repositories are unavailable"));
        }
        return sysUserDomainRepository.load(new UserId(userId))
                .filter(user -> !Boolean.TRUE.equals(user.getDeleteStatus()))
                .switchIfEmpty(Mono.error(new UserNotFoundException(userId)))
                .flatMap(user -> Mono.zip(writeLookupQuerySupport.userRolesByUser(userId),
                                writeLookupQuerySupport.userPostsByUser(userId))
                        .flatMap(tuple -> {
                            List<Long> linkedRoleIds = tuple.getT1().stream()
                                    .filter(link -> !Boolean.TRUE.equals(link.getDeleteStatus()))
                                    .filter(link -> link.getUserId() != null
                                            && userId.equals(link.getUserId().value()))
                                    .filter(link -> link.getRoleId() != null
                                            && link.getRoleId().value() != null)
                                    .map(link -> link.getRoleId().value())
                                    .distinct()
                                    .toList();
                            return writeLookupQuerySupport.rolesByIds(linkedRoleIds)
                                    .map(roleDomains -> {
                                        Map<Long, SysRoleDomain> roleById = new LinkedHashMap<>();
                                        for (SysRoleDomain role : roleDomains) {
                                            if (!Boolean.TRUE.equals(role.getDeleteStatus())
                                                    && role.getRoleId() != null
                                                    && role.getRoleId().value() != null) {
                                                roleById.put(role.getRoleId().value(), role);
                                            }
                                        }
                                        List<SysRoleDomain> roles = linkedRoleIds.stream()
                                                .map(roleById::get)
                                                .filter(Objects::nonNull)
                                                .toList();
                                        List<Long> roleIds = roles.stream()
                                                .map(role -> role.getRoleId().value())
                                                .toList();
                                        List<String> roleCodes = roles.stream()
                                                .map(role -> role.getRoleBasicInfo() == null
                                                        ? null : role.getRoleBasicInfo().roleCode())
                                                .toList();
                                        List<Long> postIds = tuple.getT2().stream()
                                                .filter(link -> !Boolean.TRUE.equals(link.getDeleteStatus()))
                                                .filter(link -> link.getUserPostInfo() != null
                                                        && userId.equals(link.getUserPostInfo().userId()))
                                                .map(SysUserPostDomain::getUserPostInfo)
                                                .map(info -> info.postId())
                                                .filter(java.util.Objects::nonNull)
                                                .distinct()
                                                .toList();
                                        Long deptId = user.getDeptId();
                                        List<Long> deptAncestors = deptId == null ? List.of() : List.of(deptId);
                                        String username = user.getAccount() == null
                                                || user.getAccount().getUsername() == null
                                                ? null : user.getAccount().getUsername().value();
                                        return new UserSubjects(userId, username, roleIds, roleCodes, deptId,
                                                deptAncestors, postIds, roleCodes.contains(ADMIN_ROLE_CODE));
                                    });
                        }));
    }

    private static List<Long> deptAncestorChain(Long deptId, Map<Long, Long> parentByDeptId) {
        List<Long> chain = new ArrayList<>();
        Long cursor = deptId;
        while (cursor != null && cursor != 0L && !chain.contains(cursor)) {
            chain.add(cursor);
            cursor = parentByDeptId.get(cursor);
        }
        return chain;
    }

    public boolean matches(ParsedRule rule, UserSubjects subjects) {
        if (rule == null || subjects == null) {
            return false;
        }
        if (!Collections.disjoint(rule.roleIds(), subjects.roleIds())) {
            return true;
        }
        if (subjects.deptId() != null && rule.deptIds().contains(subjects.deptId())) {
            return true;
        }
        if (!Collections.disjoint(rule.deptTreeIds(), subjects.deptAncestorIds())) {
            return true;
        }
        if (!Collections.disjoint(rule.postIds(), subjects.postIds())) {
            return true;
        }
        return rule.userIds().contains(subjects.userId());
    }

    public ColumnScopeResult merge(List<ParsedRule> hits) {
        if (hits == null || hits.isEmpty()) {
            return ColumnScopeResult.all();
        }
        Set<String> fields = new LinkedHashSet<>();
        Map<String, String> labels = new LinkedHashMap<>();
        for (ParsedRule hit : hits) {
            for (FieldRule fieldRule : hit.fieldRules()) {
                fields.add(fieldRule.key());
                labels.putIfAbsent(fieldRule.key(), fieldRule.label());
            }
        }
        return ColumnScopeResult.of(fields, labels);
    }

    public ParsedRule parseRule(PermissionColumnRuleEntity entity) {
        return new ParsedRule(entity.getId(), entity.getMenuId(), parseIds(entity.getRoleIds()),
                parseIds(entity.getDeptIds()), parseIds(entity.getDeptTreeIds()),
                parseIds(entity.getPostIds()), parseIds(entity.getUserIds()),
                parseFieldRules(entity.getFieldRules()));
    }

    private List<Long> parseIds(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return objectMapper.readValue(json, LONG_LIST);
        } catch (JsonProcessingException ex) {
            throw new RuntimeException("Failed to read permission column rule subjects", ex);
        }
    }

    private List<FieldRule> parseFieldRules(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return objectMapper.readValue(json, FIELD_RULE_LIST);
        } catch (JsonProcessingException ex) {
            throw new RuntimeException("Failed to read permission column field rules", ex);
        }
    }

    public Mono<Map<Long, List<ParsedRule>>> loadRulesByMenuIds(List<Long> menuIds) {
        if (menuIds == null || menuIds.isEmpty()) {
            return Mono.just(Map.of());
        }
        return permissionColumnRuleRepository.findByMenuIdInAndDeleteStatus(menuIds, false)
                .collectList()
                .map(entities -> entities.stream()
                        .map(this::parseRule)
                        .collect(Collectors.groupingBy(ParsedRule::menuId)));
    }

    public Mono<Map<Long, SysMenuEntity>> loadMenusByIds(Set<Long> menuIds) {
        if (menuIds == null || menuIds.isEmpty()) {
            return Mono.just(Map.of());
        }
        return Flux.fromIterable(menuIds)
                .flatMap(id -> r2dbcEntityTemplate.select(SysMenuEntity.class)
                        .matching(Query.query(Criteria.where("id").is(id).and("deleteStatus").is(false)))
                        .one())
                .collectMap(SysMenuEntity::getId, Function.identity());
    }

    public Mono<ColumnScope> resolveRead(Set<String> classNames) {
        if (classNames == null || classNames.isEmpty()) {
            return Mono.just(ColumnScope.none());
        }
        return ReactiveSecurityUtils.getCurrentUser()
                .flatMap(authUser -> loadSubjects(authUser.getUserId().value())
                        .flatMap(subjects -> resolveRead(subjects, classNames)))
                .defaultIfEmpty(ColumnScope.none())
                .onErrorResume(e -> {
                    log.warn(message("log.permissionColumn.scope.readFailedByClasses",
                            classNames, e.getMessage()));
                    return Mono.just(ColumnScope.none());
                });
    }

    public Mono<ColumnScope> resolveRead(UserSubjects subjects, Set<String> classNames) {
        if (subjects == null || subjects.admin() || classNames == null || classNames.isEmpty()) {
            return Mono.just(ColumnScope.none());
        }
        return Flux.fromIterable(classNames)
                .flatMap(className -> excludedFields(subjects, className, ColumnRuleAction.READ)
                        .map(fields -> Map.entry(className, fields)))
                .collectMap(Map.Entry::getKey, Map.Entry::getValue)
                .map(ColumnScope::of)
                .onErrorResume(e -> {
                    log.warn(message("log.permissionColumn.scope.readFailedByUser",
                            subjects.userId(), classNames, e.getMessage()));
                    return Mono.just(ColumnScope.none());
                });
    }

    private Mono<Set<String>> excludedFields(UserSubjects subjects, String className, ColumnRuleAction action) {
        String key = CACHE_KEY_PREFIX + subjects.userId() + ":" + className + ":" + action.name();
        return Mono.deferContextual(context -> {
            boolean writePath = DataSourceRoute.isWrite(context);
            return reactiveRedisCacheHelper.getOrLoad(key, ColumnScopeExclusions.class, CACHE_TTL,
                            () -> (writePath ? loadExclusionsFromEvents(subjects, className, action)
                                    : loadExclusionsFromRead(subjects, className, action))
                                    .map(ColumnScopeExclusions::of))
                    .map(stored -> stored == null || stored.getExcludedFields() == null
                            ? Set.<String>of()
                            : new LinkedHashSet<>(stored.getExcludedFields()))
                    .switchIfEmpty(Mono.just(Set.of()));
        });
    }

    private Mono<List<String>> loadExclusionsFromRead(UserSubjects subjects, String className,
                                                      ColumnRuleAction action) {
        return permissionColumnRuleRepository.findByTargetClassAndDeleteStatus(className, false)
                .filter(entity -> action.name().equalsIgnoreCase(
                        entity.getAction() == null ? "" : entity.getAction()))
                .filter(entity -> matchesSubjects(parseRule(entity), subjects))
                .map(entity -> parseFieldNames(entity.getExcludedFields()))
                .reduce(new LinkedHashSet<String>(), (acc, fields) -> {
                    acc.addAll(fields);
                    return acc;
                })
                .map(set -> List.copyOf(set));
    }

    private Mono<List<String>> loadExclusionsFromEvents(UserSubjects subjects, String className,
                                                        ColumnRuleAction action) {
        if (permissionColumnRuleDomainRepository == null || writeLookupQuerySupport == null) {
            return Mono.error(new IllegalStateException("Permission column event repository is unavailable"));
        }
        List<Long> deptIds = new ArrayList<>();
        if (subjects.deptId() != null) {
            deptIds.add(subjects.deptId());
        }
        for (Long ancestorId : subjects.deptAncestorIds()) {
            if (ancestorId != null && !deptIds.contains(ancestorId)) {
                deptIds.add(ancestorId);
            }
        }
        return writeLookupQuerySupport.columnRulesByAnySubject(subjects.roleIds(), deptIds,
                        subjects.postIds(), List.of(subjects.userId()))
                .flatMapMany(Flux::fromIterable)
                .filter(domain -> !Boolean.TRUE.equals(domain.getDeleteStatus()))
                .map(PermissionColumnRuleDomain::getPermissionColumnRuleBasicInfo)
                .filter(java.util.Objects::nonNull)
                .filter(info -> className.equals(info.targetClass()))
                .filter(info -> action.equals(info.action()))
                .filter(info -> matches(parseRule(info, null), subjects))
                .map(PermissionColumnRuleBasicInfo::excludedFieldNames)
                .reduce(new LinkedHashSet<String>(), (acc, fields) -> {
                    acc.addAll(fields);
                    return acc;
                })
                .map(set -> List.copyOf(set));
    }

    private ParsedRule parseRule(PermissionColumnRuleBasicInfo info, Long menuId) {
        return new ParsedRule(null, menuId, info.roleIds(), info.deptIds(), info.deptTreeIds(),
                info.postIds(), info.userIds(), List.of());
    }

    private boolean matchesSubjects(ParsedRule rule, UserSubjects subjects) {
        return matches(rule, subjects);
    }

    public List<String> excludedFieldNames(PermissionColumnRuleEntity entity) {
        return entity == null ? List.of() : parseFieldNames(entity.getExcludedFields());
    }

    private List<String> parseFieldNames(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return objectMapper.readValue(json, STRING_LIST);
        } catch (JsonProcessingException ex) {
            throw new RuntimeException("Failed to read permission column excluded fields", ex);
        }
    }

    public Mono<Set<String>> resolveWrite(Class<?> commandType, ColumnRuleAction action) {
        if (commandType == null || action == null) {
            return Mono.just(Set.of());
        }
        return ReactiveSecurityUtils.getCurrentUser()
                .flatMap(authUser -> loadSubjects(authUser.getUserId().value())
                        .flatMap(subjects -> resolveWrite(subjects, commandType, action)))
                .defaultIfEmpty(Set.of())
                .onErrorResume(e -> {
                    log.warn(message("log.permissionColumn.scope.writeFailedByAction",
                            commandType.getName(), action, e.getMessage()));
                    return Mono.just(Set.of());
                });
    }

    public Mono<Set<String>> resolveWrite(UserSubjects subjects, Class<?> commandType, ColumnRuleAction action) {
        if (subjects == null || commandType == null || action == null || subjects.admin()) {
            return Mono.just(Set.of());
        }
        return excludedFields(subjects, commandType.getName(), action)
                .onErrorResume(e -> {
                    log.warn(message("log.permissionColumn.scope.writeFailedByUser",
                            subjects.userId(), commandType.getName(), action, e.getMessage()));
                    return Mono.just(Set.of());
                });
    }

    private String message(String key, Object... args) {
        if (messageSource == null) {
            return key;
        }
        return messageSource.getMessage(key, args, (Locale) null);
    }

    @Data
    public static class ColumnScopeExclusions {

        private List<String> excludedFields;

        public static ColumnScopeExclusions of(java.util.Collection<String> fields) {
            ColumnScopeExclusions value = new ColumnScopeExclusions();
            value.setExcludedFields(fields == null ? List.of() : List.copyOf(fields));
            return value;
        }
    }
}
