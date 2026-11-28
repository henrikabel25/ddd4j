package com.ddd4j.application.service.permissionColumn;

import com.ddd4j.application.service.permissionColumn.dto.PermissionColumnPreviewQuery;
import com.ddd4j.application.service.permissionColumn.dto.PermissionColumnPreviewView;
import com.ddd4j.domain.permissionColumn.ColumnRuleAction;
import com.ddd4j.infrastructure.persistence.entity.PermissionColumnRuleEntity;
import com.ddd4j.infrastructure.persistence.entity.SysDeptEntity;
import com.ddd4j.infrastructure.persistence.entity.SysPostEntity;
import com.ddd4j.infrastructure.persistence.entity.SysRoleEntity;
import com.ddd4j.infrastructure.persistence.entity.SysUserEntity;
import com.ddd4j.infrastructure.persistence.r2dbc.SysRoleRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.r2dbc.core.R2dbcEntityTemplate;
import org.springframework.data.relational.core.query.Criteria;
import org.springframework.data.relational.core.query.Query;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class PermissionColumnPreviewService {

    private final ColumnScopeResolver columnScopeResolver;

    private final R2dbcEntityTemplate r2dbcEntityTemplate;

    private final SysRoleRepository sysRoleRepository;

    private final ColumnConsoleScopeGuard consoleScopeGuard;

    public Mono<PermissionColumnPreviewView> preview(PermissionColumnPreviewQuery query) {
        String classFilter = query == null || query.getTargetClass() == null || query.getTargetClass().isBlank()
                ? null : query.getTargetClass().trim();
        return consoleScopeGuard.isOwner().flatMap(owner -> {
            if (owner) {
                return doPreview(query, classFilter, null);
            }
            Mono<Void> access = classFilter == null ? Mono.empty()
                    : consoleScopeGuard.requireClassAccess(classFilter);
            return access.then(Mono.defer(() -> consoleScopeGuard.accessibleClasses()
                    .flatMap(accessible -> consoleScopeGuard.visibleFields(accessible)
                            .flatMap(operatorVisible -> doPreview(query, classFilter, operatorVisible)))));
        });
    }

    private Mono<PermissionColumnPreviewView> doPreview(PermissionColumnPreviewQuery query, String classFilter,
                                                        Map<String, Set<String>> operatorVisible) {
        return columnScopeResolver.loadSubjects(query.getUserId())
                .flatMap(subjects -> loadRuleRows(classFilter)
                        .filter(entity -> operatorVisible == null
                                || operatorVisible.containsKey(trim(entity.getTargetClass())))
                        .collectList()
                        .flatMap(entities -> Mono.zip(loadSubjectProfile(subjects), loadSubjectNames(subjects, entities))
                                .map(tuple -> build(subjects, tuple.getT1(), tuple.getT2(), entities, operatorVisible))));
    }

    private Flux<PermissionColumnRuleEntity> loadRuleRows(String classFilter) {
        Criteria criteria = Criteria.where("delete_status").is(false);
        if (classFilter != null) {
            criteria = criteria.and(Criteria.where("target_class").is(classFilter));
        }
        return r2dbcEntityTemplate.select(PermissionColumnRuleEntity.class)
                .matching(Query.query(criteria))
                .all();
    }

    private PermissionColumnPreviewView build(ColumnScopeResolver.UserSubjects subjects,
                                              PermissionColumnPreviewView.Subjects profile,
                                              SubjectNames names,
                                              List<PermissionColumnRuleEntity> entities,
                                              Map<String, Set<String>> operatorVisible) {
        PermissionColumnPreviewView view = new PermissionColumnPreviewView();
        view.setUserId(subjects.userId());
        view.setUsername(subjects.username());
        view.setAdmin(subjects.admin());
        view.setSubjects(profile);
        view.setItems(items(subjects, names, entities, operatorVisible));
        return view;
    }

    private List<PermissionColumnPreviewView.Item> items(ColumnScopeResolver.UserSubjects subjects,
                                                         SubjectNames names,
                                                         List<PermissionColumnRuleEntity> entities,
                                                         Map<String, Set<String>> operatorVisible) {
        Map<String, Map<ColumnRuleAction, List<PermissionColumnRuleEntity>>> byClassAction = new java.util.TreeMap<>();
        for (PermissionColumnRuleEntity entity : entities) {
            String className = entity.getTargetClass();
            ColumnRuleAction action = actionOrNull(entity.getAction());
            if (className == null || className.isBlank() || action == null) {
                continue;
            }
            byClassAction.computeIfAbsent(className.trim(), key -> new java.util.EnumMap<>(ColumnRuleAction.class))
                    .computeIfAbsent(action, key -> new ArrayList<>())
                    .add(entity);
        }
        List<PermissionColumnPreviewView.Item> items = new ArrayList<>();
        byClassAction.forEach((className, byAction) -> {
            Set<String> visible = operatorVisible == null ? null
                    : operatorVisible.getOrDefault(className, Set.of());
            for (ColumnRuleAction action : List.of(ColumnRuleAction.READ, ColumnRuleAction.CREATE,
                    ColumnRuleAction.UPDATE)) {
                List<PermissionColumnRuleEntity> rows = byAction.get(action);
                if (rows == null || rows.isEmpty()) {
                    continue;
                }
                items.add(item(className, action, subjects, names, rows, visible));
            }
        });
        return items;
    }

    private PermissionColumnPreviewView.Item item(String className, ColumnRuleAction action,
                                                  ColumnScopeResolver.UserSubjects subjects,
                                                  SubjectNames names,
                                                  List<PermissionColumnRuleEntity> rows,
                                                  Set<String> operatorVisible) {
        PermissionColumnPreviewView.Item item = new PermissionColumnPreviewView.Item();
        item.setTargetClass(className);
        item.setAction(action.name());
        item.setExempt(subjects.admin());
        List<PermissionColumnRuleEntity> hitRows = subjects.admin() ? List.of() : rows.stream()
                .filter(row -> columnScopeResolver.matches(columnScopeResolver.parseRule(row), subjects))
                .sorted(Comparator.comparing(PermissionColumnRuleEntity::getId))
                .toList();
        item.setHits(hitRows.stream().map(row -> toHit(row, subjects, names, operatorVisible)).toList());
        Set<String> merged = new LinkedHashSet<>();
        hitRows.forEach(row -> merged.addAll(visibleOnly(columnScopeResolver.excludedFieldNames(row), operatorVisible)));
        item.setMergedExcluded(merged.stream().sorted().toList());
        return item;
    }

    private PermissionColumnPreviewView.Hit toHit(PermissionColumnRuleEntity entity,
                                                  ColumnScopeResolver.UserSubjects subjects,
                                                  SubjectNames names,
                                                  Set<String> operatorVisible) {
        PermissionColumnPreviewView.Hit hit = new PermissionColumnPreviewView.Hit();
        hit.setRuleId(entity.getId());
        ColumnScopeResolver.ParsedRule rule = columnScopeResolver.parseRule(entity);
        List<String> reasons = new ArrayList<>();
        rule.roleIds().stream()
                .filter(subjects.roleIds()::contains)
                .map(id -> "角色:" + names.roleNames().getOrDefault(id, String.valueOf(id)))
                .forEach(reasons::add);
        if (subjects.deptId() != null && rule.deptIds().contains(subjects.deptId())) {
            reasons.add("部门:" + names.deptNames().getOrDefault(subjects.deptId(), String.valueOf(subjects.deptId())));
        }
        rule.deptTreeIds().stream()
                .filter(subjects.deptAncestorIds()::contains)
                .map(id -> "部门以及以下:" + names.deptNames().getOrDefault(id, String.valueOf(id)))
                .forEach(reasons::add);
        rule.postIds().stream()
                .filter(subjects.postIds()::contains)
                .map(id -> "岗位:" + names.postNames().getOrDefault(id, String.valueOf(id)))
                .forEach(reasons::add);
        if (rule.userIds().contains(subjects.userId())) {
            reasons.add("人员:" + names.usernames().getOrDefault(subjects.userId(), subjects.username()));
        }
        hit.setReasons(reasons);
        hit.setExcludedFields(visibleOnly(columnScopeResolver.excludedFieldNames(entity), operatorVisible).stream()
                .sorted()
                .toList());
        return hit;
    }

    private static List<String> visibleOnly(List<String> fieldNames, Set<String> operatorVisible) {
        if (operatorVisible == null) {
            return fieldNames;
        }
        return fieldNames.stream().filter(operatorVisible::contains).toList();
    }

    private static String trim(String value) {
        return value == null ? null : value.trim();
    }

    private static ColumnRuleAction actionOrNull(String raw) {
        try {
            return ColumnRuleAction.from(raw);
        } catch (RuntimeException ex) {
            return null;
        }
    }

    /**
     * Portrait of the previewed user: role names, direct department, post names,
     * in the order the subject snapshot lists their ids.
     */
    private Mono<PermissionColumnPreviewView.Subjects> loadSubjectProfile(ColumnScopeResolver.UserSubjects subjects) {
        Mono<Map<Long, String>> roleNamesById = Flux.fromIterable(subjects.roleIds())
                .flatMap(sysRoleRepository::findById)
                .collectMap(SysRoleEntity::getId, SysRoleEntity::getRoleName);
        Mono<String> deptName = subjects.deptId() == null
                ? Mono.just("")
                : r2dbcEntityTemplate.select(SysDeptEntity.class)
                        .matching(Query.query(Criteria.where("id").is(subjects.deptId()).and("deleteStatus").is(false)))
                        .one()
                        .map(SysDeptEntity::getDeptName)
                        .defaultIfEmpty("");
        Mono<Map<Long, String>> postNamesById = Flux.fromIterable(subjects.postIds())
                .flatMap(id -> r2dbcEntityTemplate.select(SysPostEntity.class)
                        .matching(Query.query(Criteria.where("id").is(id).and("deleteStatus").is(false)))
                        .one())
                .collectMap(SysPostEntity::getId, SysPostEntity::getPostName);
        return Mono.zip(roleNamesById, deptName, postNamesById)
                .map(tuple -> {
                    PermissionColumnPreviewView.Subjects profile = new PermissionColumnPreviewView.Subjects();
                    profile.setRoleNames(subjects.roleIds().stream()
                            .map(id -> tuple.getT1().get(id))
                            .filter(Objects::nonNull)
                            .toList());
                    profile.setDeptNames(tuple.getT2().isEmpty() ? List.of() : List.of(tuple.getT2()));
                    profile.setPostNames(subjects.postIds().stream()
                            .map(id -> tuple.getT3().get(id))
                            .filter(Objects::nonNull)
                            .toList());
                    return profile;
                });
    }

    private Mono<SubjectNames> loadSubjectNames(ColumnScopeResolver.UserSubjects subjects,
                                                List<PermissionColumnRuleEntity> entities) {
        Set<Long> roleIds = new TreeSet<>();
        Set<Long> deptIds = new TreeSet<>();
        Set<Long> postIds = new TreeSet<>();
        Set<Long> userIds = new TreeSet<>();
        for (PermissionColumnRuleEntity entity : entities) {
            ColumnScopeResolver.ParsedRule rule = columnScopeResolver.parseRule(entity);
            roleIds.addAll(rule.roleIds());
            deptIds.addAll(rule.deptIds());
            deptIds.addAll(rule.deptTreeIds());
            postIds.addAll(rule.postIds());
            userIds.addAll(rule.userIds());
        }
        Mono<Map<Long, String>> roleNames = Flux.fromIterable(roleIds)
                .flatMap(sysRoleRepository::findById)
                .collectMap(SysRoleEntity::getId, SysRoleEntity::getRoleName);
        Mono<Map<Long, String>> deptNames = Flux.fromIterable(deptIds)
                .flatMap(id -> r2dbcEntityTemplate.select(SysDeptEntity.class)
                        .matching(Query.query(Criteria.where("id").is(id).and("deleteStatus").is(false)))
                        .one())
                .collectMap(SysDeptEntity::getId, SysDeptEntity::getDeptName);
        Mono<Map<Long, String>> postNames = Flux.fromIterable(postIds)
                .flatMap(id -> r2dbcEntityTemplate.select(SysPostEntity.class)
                        .matching(Query.query(Criteria.where("id").is(id).and("deleteStatus").is(false)))
                        .one())
                .collectMap(SysPostEntity::getId, SysPostEntity::getPostName);
        Mono<Map<Long, String>> usernames = Flux.fromIterable(userIds)
                .flatMap(id -> r2dbcEntityTemplate.select(SysUserEntity.class)
                        .matching(Query.query(Criteria.where("id").is(id).and("deleteStatus").is(false)))
                        .one())
                .collectMap(SysUserEntity::getId, SysUserEntity::getUsername);
        return Mono.zip(roleNames, deptNames, postNames, usernames)
                .map(tuple -> new SubjectNames(tuple.getT1(), tuple.getT2(), tuple.getT3(), tuple.getT4()));
    }

    private record SubjectNames(Map<Long, String> roleNames, Map<Long, String> deptNames,
                                Map<Long, String> postNames, Map<Long, String> usernames) {
    }
}
