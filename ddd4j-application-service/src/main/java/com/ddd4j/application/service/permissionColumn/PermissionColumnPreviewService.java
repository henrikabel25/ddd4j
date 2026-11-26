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

/**
 * 列权限生效预览（Permission 上下文 OHS，子域 11，<b>序号 13 起坐标 = (数据类, 动作)</b>）。
 *
 * <h2>一张卡 = 一个 (targetClass, action)</h2>
 * 卡全集 = 规则行里出现过的 (数据类, 动作) 组合（{@code READ / CREATE / UPDATE} 三值之外的历史 action 值不出卡），
 * 传 {@code targetClass} 只看该类。每张卡给：命中该用户的规则明细（主体 id 已翻译成名称）+ 这些规则
 * {@code excluded_fields} 的并集 = 该用户在这个动作上真正看不到的列。
 *
 * <h2>与运行期同一套判定（本类存在的意义）</h2>
 * 判定 primitives 一律取 {@link ColumnScopeResolver}，不在本类重写：
 * 「这条规则命不命中该用户」用 {@link ColumnScopeResolver#matches}（与运行期 {@code matchesSubjects} 同一个方法），
 * 「规则屏蔽了哪些列」用 {@link ColumnScopeResolver#excludedFieldNames}（与运行期 {@code loadExclusions}
 * 同一个 JSON 解析函数）。本类只做<b>并集</b>这一步（{@code LinkedHashSet} 收口 + 排序），
 * 而并集本身就是运行期 {@code loadExclusions} 的收口动作，两侧不会分叉出第二种结果。
 *
 * <h2>ADMIN 豁免</h2>
 * {@code admin=true} 的用户运行期不剔列（D9 短路），故卡片 {@code exempt=true} 且 {@code mergedExcluded} 为空数组
 * —— 预览因此不会显示"管理员看不到某列"这种运行期不存在的结论。
 *
 * <h2>黑名单语义下没有 mergedAll 概念</h2>
 * 旧白名单坐标里"该组没配规则 = 全可见"要靠 {@code mergedAll=true} 表达；黑名单下"没命中"与"命中但一个叉都没打"
 * 都是"不屏蔽任何列"，因此 {@code mergedExcluded} 空数组就足矣（D20）。
 *
 * <h2>第五主体「部门以及以下」按祖先链命中（D25）</h2>
 * {@code dept_tree_ids} 存的是<b>父部门</b>：判定同样走 {@link ColumnScopeResolver#matches}，命中条件是
 * "该父部门出现在用户直属部门的祖先链里"。所以配父部门、子部门的人也被屏蔽，预览与运行期同时成立；
 * 命中原因里会写明是靠哪个父部门管到的（前缀「部门以及以下:」，与「部门:」精确相等那条分开）。
 */
@Service
@RequiredArgsConstructor
public class PermissionColumnPreviewService {

    private final ColumnScopeResolver columnScopeResolver;

    private final R2dbcEntityTemplate r2dbcEntityTemplate;

    private final SysRoleRepository sysRoleRepository;

    public Mono<PermissionColumnPreviewView> preview(PermissionColumnPreviewQuery query) {
        String classFilter = query == null || query.getTargetClass() == null || query.getTargetClass().isBlank()
                ? null : query.getTargetClass().trim();
        return columnScopeResolver.loadSubjects(query.getUserId())
                .flatMap(subjects -> loadRuleRows(classFilter)
                        .collectList()
                        .flatMap(entities -> Mono.zip(loadSubjectProfile(subjects), loadSubjectNames(subjects, entities))
                                .map(tuple -> build(subjects, tuple.getT1(), tuple.getT2(), entities))));
    }

    /**
     * 参与预览的规则行：坐标收敛后规则行按 {@code target_class} 取；传了就只看该类。
     * <p>{@code menu_id} 那套老坐标行（{@code target_class} 为空的历史白名单行）不进预览：
     * 它们已经不在运行期读/写路径上（{@code ColumnScopeResolver} 只按 targetClass 取规则），
     * 列进预览会变成"预览说有、运行期不管"的假线索。老行由「失效规则」面板另行提示迁移。
     */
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
                                              List<PermissionColumnRuleEntity> entities) {
        PermissionColumnPreviewView view = new PermissionColumnPreviewView();
        view.setUserId(subjects.userId());
        view.setUsername(subjects.username());
        view.setAdmin(subjects.admin());
        view.setSubjects(profile);
        view.setItems(items(subjects, names, entities));
        return view;
    }

    /**
     * 按 (数据类, 动作) 出卡：类名升序 → 动作按 读 / 新建 / 更新 固定序（与配置台三张卡同序，方便对照）。
     */
    private List<PermissionColumnPreviewView.Item> items(ColumnScopeResolver.UserSubjects subjects,
                                                         SubjectNames names,
                                                         List<PermissionColumnRuleEntity> entities) {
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
            for (ColumnRuleAction action : List.of(ColumnRuleAction.READ, ColumnRuleAction.CREATE,
                    ColumnRuleAction.UPDATE)) {
                List<PermissionColumnRuleEntity> rows = byAction.get(action);
                if (rows == null || rows.isEmpty()) {
                    continue;
                }
                items.add(item(className, action, subjects, names, rows));
            }
        });
        return items;
    }

    private PermissionColumnPreviewView.Item item(String className, ColumnRuleAction action,
                                                  ColumnScopeResolver.UserSubjects subjects,
                                                  SubjectNames names,
                                                  List<PermissionColumnRuleEntity> rows) {
        PermissionColumnPreviewView.Item item = new PermissionColumnPreviewView.Item();
        item.setTargetClass(className);
        item.setAction(action.name());
        item.setExempt(subjects.admin());
        List<PermissionColumnRuleEntity> hitRows = subjects.admin() ? List.of() : rows.stream()
                .filter(row -> columnScopeResolver.matches(columnScopeResolver.parseRule(row), subjects))
                .sorted(Comparator.comparing(PermissionColumnRuleEntity::getId))
                .toList();
        item.setHits(hitRows.stream().map(row -> toHit(row, subjects, names)).toList());
        Set<String> merged = new LinkedHashSet<>();
        hitRows.forEach(row -> merged.addAll(columnScopeResolver.excludedFieldNames(row)));
        item.setMergedExcluded(merged.stream().sorted().toList());
        return item;
    }

    private PermissionColumnPreviewView.Hit toHit(PermissionColumnRuleEntity entity,
                                                  ColumnScopeResolver.UserSubjects subjects,
                                                  SubjectNames names) {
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
        hit.setExcludedFields(columnScopeResolver.excludedFieldNames(entity).stream()
                .sorted()
                .toList());
        return hit;
    }

    /**
     * 动作解析：空白或不在三值内（历史白名单行的遗留 action 写法）→ {@code null}，该行不出卡。
     * 这里不吃异常，预览不能因为一行脏数据整页 500。
     */
    private static ColumnRuleAction actionOrNull(String raw) {
        try {
            return ColumnRuleAction.from(raw);
        } catch (RuntimeException ex) {
            return null;
        }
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

    /**
     * 规则行里出现的主体 id → 名称，用来把命中原因翻译成人能读的话（角色名 / 部门名 / 岗位名 / 用户名）。
     */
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
