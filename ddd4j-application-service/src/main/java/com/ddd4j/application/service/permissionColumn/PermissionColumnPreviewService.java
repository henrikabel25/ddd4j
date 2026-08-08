package com.ddd4j.application.service.permissionColumn;

import com.ddd4j.application.service.permissionColumn.dto.PermissionColumnPreviewQuery;
import com.ddd4j.application.service.permissionColumn.dto.PermissionColumnPreviewView;
import com.ddd4j.infrastructure.persistence.entity.PermissionColumnRuleEntity;
import com.ddd4j.infrastructure.persistence.entity.SysDeptEntity;
import com.ddd4j.infrastructure.persistence.entity.SysMenuEntity;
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
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 列权限生效预览（Permission 上下文 OHS）：选用户输出其在全部已配规则按钮下的
 * 命中规则明细（主体命中原因已翻译为名称）与经 ColumnScopeResolver 全链路解析的并集结果。
 * items 覆盖所有配了规则的按钮，外加 create 兄弟兜底命中的 create 按钮（fallbackFromMenuId 标注来源）。
 */
@Service
@RequiredArgsConstructor
public class PermissionColumnPreviewService {

    private static final String CREATE_PERMISSION_SUFFIX = ":create";

    private static final String UPDATE_PERMISSION_SUFFIX = ":update";

    private final ColumnScopeResolver columnScopeResolver;

    private final R2dbcEntityTemplate r2dbcEntityTemplate;

    private final SysRoleRepository sysRoleRepository;

    public Mono<PermissionColumnPreviewView> preview(PermissionColumnPreviewQuery query) {
        return columnScopeResolver.loadSubjects(query.getUserId())
                .flatMap(subjects -> r2dbcEntityTemplate.select(PermissionColumnRuleEntity.class)
                        .matching(Query.query(Criteria.where("delete_status").is(false)))
                        .all()
                        .collectList()
                        .flatMap(entities -> build(subjects, entities)));
    }

    private Mono<PermissionColumnPreviewView> build(ColumnScopeResolver.UserSubjects subjects,
                                                    List<PermissionColumnRuleEntity> entities) {
        return loadSubjectProfile(subjects).flatMap(profile -> {
            PermissionColumnPreviewView view = new PermissionColumnPreviewView();
            view.setUserId(subjects.userId());
            view.setUsername(subjects.username());
            view.setAdmin(subjects.admin());
            view.setSubjects(profile);
            if (entities.isEmpty()) {
                view.setItems(List.of());
                return Mono.just(view);
            }
            return buildItems(subjects, entities, view);
        });
    }

    /**
     * 被预览用户的主体画像：全部角色名（sys_user_role → sys_role）+ 直属部门名（sys_dept）
     * + 全部任职岗位名（sys_user_post → sys_post），按主体快照中的 id 顺序输出。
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

    private Mono<PermissionColumnPreviewView> buildItems(ColumnScopeResolver.UserSubjects subjects,
                                                         List<PermissionColumnRuleEntity> entities,
                                                         PermissionColumnPreviewView view) {
        Map<Long, List<ColumnScopeResolver.ParsedRule>> rulesByMenu = entities.stream()
                .map(columnScopeResolver::parseRule)
                .collect(Collectors.groupingBy(ColumnScopeResolver.ParsedRule::menuId));
        return columnScopeResolver.loadMenusByIds(rulesByMenu.keySet())
                .flatMap(menuMap -> {
                    // 配了规则的按钮按父页面归组，逐页面加载全部子按钮（兜底 create 卡片需要兄弟按钮）
                    Set<Long> parentIds = rulesByMenu.keySet().stream()
                            .map(menuMap::get)
                            .filter(m -> m != null && m.getParentId() != null)
                            .map(SysMenuEntity::getParentId)
                            .collect(Collectors.toSet());
                    return loadButtonsByParentIds(parentIds)
                            .flatMap(buttonsByParent -> loadSubjectNames(subjects, rulesByMenu)
                                    .flatMap(names -> assembleItems(subjects, rulesByMenu, buttonsByParent, names))
                                    .map(items -> {
                                        view.setItems(items);
                                        return view;
                                    }));
                });
    }

    private Mono<Map<Long, List<SysMenuEntity>>> loadButtonsByParentIds(Set<Long> parentIds) {
        if (parentIds.isEmpty()) {
            return Mono.just(Map.of());
        }
        return Flux.fromIterable(parentIds)
                .flatMap(parentId -> r2dbcEntityTemplate.select(SysMenuEntity.class)
                        .matching(Query.query(Criteria.where("parentId").is(parentId)
                                .and("menuType").is(3).and("deleteStatus").is(false)))
                        .all()
                        .collectList()
                        .map(buttons -> Map.entry(parentId, buttons)))
                .collectMap(Map.Entry::getKey, Map.Entry::getValue);
    }

    /**
     * 命中主体 id → 名称翻译表（角色/部门/岗位/用户），仅加载实际命中的主体。
     */
    private Mono<SubjectNames> loadSubjectNames(ColumnScopeResolver.UserSubjects subjects,
                                                Map<Long, List<ColumnScopeResolver.ParsedRule>> rulesByMenu) {
        Set<Long> roleIds = new HashSet<>();
        Set<Long> deptIds = new HashSet<>();
        Set<Long> postIds = new HashSet<>();
        Set<Long> userIds = new HashSet<>();
        for (List<ColumnScopeResolver.ParsedRule> rules : rulesByMenu.values()) {
            for (ColumnScopeResolver.ParsedRule rule : rules) {
                if (!columnScopeResolver.matches(rule, subjects)) {
                    continue;
                }
                rule.roleIds().stream().filter(subjects.roleIds()::contains).forEach(roleIds::add);
                if (subjects.deptId() != null && rule.deptIds().contains(subjects.deptId())) {
                    deptIds.add(subjects.deptId());
                }
                rule.postIds().stream().filter(subjects.postIds()::contains).forEach(postIds::add);
                if (rule.userIds().contains(subjects.userId())) {
                    userIds.add(subjects.userId());
                }
            }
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

    private Mono<List<PermissionColumnPreviewView.Item>> assembleItems(
            ColumnScopeResolver.UserSubjects subjects,
            Map<Long, List<ColumnScopeResolver.ParsedRule>> rulesByMenu,
            Map<Long, List<SysMenuEntity>> buttonsByParent,
            SubjectNames names) {
        List<SysMenuEntity> candidates = new ArrayList<>();
        for (Map.Entry<Long, List<SysMenuEntity>> entry : buttonsByParent.entrySet()) {
            List<SysMenuEntity> buttons = entry.getValue();
            SysMenuEntity updateButton = buttons.stream()
                    .filter(b -> b.getPermission() != null && b.getPermission().endsWith(UPDATE_PERMISSION_SUFFIX))
                    .findFirst()
                    .orElse(null);
            boolean updateHasRules = updateButton != null
                    && !rulesByMenu.getOrDefault(updateButton.getId(), List.of()).isEmpty();
            for (SysMenuEntity button : buttons) {
                boolean hasRules = !rulesByMenu.getOrDefault(button.getId(), List.of()).isEmpty();
                boolean createFallback = !hasRules && updateHasRules
                        && button.getPermission() != null
                        && button.getPermission().endsWith(CREATE_PERMISSION_SUFFIX);
                if (hasRules || createFallback) {
                    candidates.add(button);
                }
            }
        }
        Map<Long, SysMenuEntity> buttonMap = buttonsByParent.values().stream()
                .flatMap(List::stream)
                .collect(Collectors.toMap(SysMenuEntity::getId, Function.identity(), (a, b) -> a));
        return Flux.fromIterable(candidates)
                .flatMap(button -> {
                    List<ColumnScopeResolver.ParsedRule> ownRules =
                            rulesByMenu.getOrDefault(button.getId(), List.of());
                    boolean fallback = ownRules.isEmpty();
                    List<PermissionColumnPreviewView.Hit> hits = ownRules.stream()
                            .filter(rule -> columnScopeResolver.matches(rule, subjects))
                            .sorted(Comparator.comparing(ColumnScopeResolver.ParsedRule::id))
                            .map(rule -> toHit(rule, subjects, names))
                            .toList();
                    return columnScopeResolver.resolve(subjects, button.getParentId(), button.getApi())
                            .map(resolved -> {
                                PermissionColumnPreviewView.Item item = new PermissionColumnPreviewView.Item();
                                item.setMenuId(button.getId());
                                item.setMenuName(button.getName());
                                item.setPermission(button.getPermission());
                                item.setApi(button.getApi());
                                item.setExempt(subjects.admin());
                                item.setFallbackFromMenuId(fallback ? findUpdateButtonId(button, buttonMap, rulesByMenu) : null);
                                item.setHits(hits);
                                item.setMergedAll(resolved.isAll());
                                item.setMergedFields(toFieldItems(resolved));
                                return item;
                            });
                })
                .collectList()
                .map(items -> {
                    items.sort(Comparator.comparing(PermissionColumnPreviewView.Item::getMenuId));
                    return items;
                });
    }

    private Long findUpdateButtonId(SysMenuEntity createButton, Map<Long, SysMenuEntity> buttonMap,
                                    Map<Long, List<ColumnScopeResolver.ParsedRule>> rulesByMenu) {
        return buttonMap.values().stream()
                .filter(b -> createButton.getParentId() != null && createButton.getParentId().equals(b.getParentId()))
                .filter(b -> b.getPermission() != null && b.getPermission().endsWith(UPDATE_PERMISSION_SUFFIX))
                .filter(b -> !rulesByMenu.getOrDefault(b.getId(), List.of()).isEmpty())
                .map(SysMenuEntity::getId)
                .findFirst()
                .orElse(null);
    }

    private PermissionColumnPreviewView.Hit toHit(ColumnScopeResolver.ParsedRule rule,
                                                  ColumnScopeResolver.UserSubjects subjects,
                                                  SubjectNames names) {
        PermissionColumnPreviewView.Hit hit = new PermissionColumnPreviewView.Hit();
        hit.setRuleId(rule.id());
        List<String> reasons = new ArrayList<>();
        rule.roleIds().stream()
                .filter(subjects.roleIds()::contains)
                .map(id -> "角色:" + names.roleNames().getOrDefault(id, String.valueOf(id)))
                .forEach(reasons::add);
        if (subjects.deptId() != null && rule.deptIds().contains(subjects.deptId())) {
            reasons.add("部门:" + names.deptNames().getOrDefault(subjects.deptId(), String.valueOf(subjects.deptId())));
        }
        rule.postIds().stream()
                .filter(subjects.postIds()::contains)
                .map(id -> "岗位:" + names.postNames().getOrDefault(id, String.valueOf(id)))
                .forEach(reasons::add);
        if (rule.userIds().contains(subjects.userId())) {
            reasons.add("用户:" + names.usernames().getOrDefault(subjects.userId(), subjects.username()));
        }
        hit.setReasons(reasons);
        hit.setFieldRules(rule.fieldRules().stream()
                .map(fieldRule -> new PermissionColumnPreviewView.FieldItem(fieldRule.key(), fieldRule.label()))
                .toList());
        return hit;
    }

    private List<PermissionColumnPreviewView.FieldItem> toFieldItems(ColumnScopeResult resolved) {
        if (resolved.isAll() || resolved.getVisibleFields() == null) {
            return List.of();
        }
        Map<String, String> labels = resolved.getFieldLabels() == null ? Map.of() : resolved.getFieldLabels();
        return resolved.getVisibleFields().stream()
                .map(key -> new PermissionColumnPreviewView.FieldItem(key, labels.getOrDefault(key, key)))
                .toList();
    }
}
