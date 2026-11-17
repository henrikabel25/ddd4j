package com.ddd4j.application.service.permissionColumn;

import com.ddd4j.application.service.permissionColumn.dto.PermissionColumnPreviewQuery;
import com.ddd4j.application.service.permissionColumn.dto.PermissionColumnPreviewView;
import com.ddd4j.domain.permissionColumn.PermissionColumnRuleBasicInfo;
import com.ddd4j.domain.permissionColumn.exception.PermissionColumnEntityGroupInvalidException;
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
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Collectors;

/**
 * 列权限生效预览（Permission 上下文 OHS，子域 11，<b>D16 逐实体组</b>）。
 *
 * <h2>坐标 = 页面 × 实体组</h2>
 * 一次预览输出该用户<b>配了规则的页面</b>里每个实体组各一张卡（传 {@code menuId} 则只看该页）：
 * 每组给出命中规则（主体命中原因已翻译为名称）+ 并集可见字段 + 该组本页接口面 {@code ownEndpoints} + 孤儿组标记。
 * 卡片的组全集 = 该页派生组 ∪ 该页规则行里的组，与 {@code ruleConsole} 同一份坐标面；因此<b>没配规则的派生组也会出一张卡</b>
 * （{@code hits} 空、{@code mergedAll=true}），直观呈现 D9"该组没配规则 = 全可见"，配置台据此对照而非猜测。
 *
 * <h2>与运行期同一套组口径（本类存在的意义）</h2>
 * 并集结果<b>不自己算</b>：每张卡取该组一条已登记 api，调
 * {@link ColumnScopeResolver#resolve(ColumnScopeResolver.UserSubjects, Long, String)} ——
 * 即 ADMIN 短路 → 页面坐标（必要时 D7 反查）→ {@code col:scope} 页面级缓存 → {@code apiGroupIndex} 定位组 →
 * {@code byGroup} 取结果这条<b>运行期原链路</b>。于是"预览说剔哪些列"与"接口真返回哪些列"必然一致，
 * 不留第二套口径。该组在本页没有登记 api（孤儿组/接口被删）时运行期定位不到组 → 预览按同一口径给
 * {@code mergedAll=true}（fail-open，D9）并标 {@code orphan=true}（"该组已无接口，请重新配置"）。
 *
 * <h2>已删除的旧按钮口径（D8/D16）</h2>
 * 原 {@code endsWith(":create")} / {@code endsWith(":update")} 的展示判定、create→update 兄弟兜底卡片
 * （{@code fallbackFromMenuId}）、"逐按钮一张卡"全部移除：同一实体的 index/create/update/recycle 按钮按权限码
 * 前两段落在<b>同一个组</b>，一份白名单，卡片按组给，不再靠后缀猜按钮。
 *
 * <h2>异常口径</h2>
 * {@code resolve(UserSubjects, Long, String)} 内部已 {@code onErrorResume} 兜 ALL（批 3 起两条入口都有），
 * 预览路径<b>不会</b>向上抛解析异常；解析失败在预览里表现为"该组全部可见"，故 {@code orphan} 与
 * {@code ownEndpoints} 是判断"为什么没剔列"的唯一线索。
 */
@Service
@RequiredArgsConstructor
public class PermissionColumnPreviewService {

    private final ColumnScopeResolver columnScopeResolver;

    private final R2dbcEntityTemplate r2dbcEntityTemplate;

    private final SysRoleRepository sysRoleRepository;

    private final EntityGroupResolver entityGroupResolver;

    public Mono<PermissionColumnPreviewView> preview(PermissionColumnPreviewQuery query) {
        Long pageIdFilter = query == null ? null : query.getMenuId();
        return columnScopeResolver.loadSubjects(query.getUserId())
                .flatMap(subjects -> loadRuleRows(pageIdFilter)
                        .collectList()
                        .flatMap(entities -> Mono.zip(loadSubjectProfile(subjects), loadSubjectNames(subjects, entities))
                                .flatMap(tuple -> build(subjects, tuple.getT1(), tuple.getT2(), entities, pageIdFilter))));
    }

    /**
     * 参与预览的规则行：坐标收敛后 {@code menu_id} 即页面 id，故按页面取；传了 {@code menuId} 只看该页。
     * 孤儿组（含 {@code entity_group} 空白/畸形的历史行）也要出现在结果里，否则管理员看不到自己配过的规则。
     */
    private Flux<PermissionColumnRuleEntity> loadRuleRows(Long pageIdFilter) {
        Criteria criteria = Criteria.where("delete_status").is(false);
        if (pageIdFilter != null) {
            criteria = criteria.and(Criteria.where("menu_id").is(pageIdFilter));
        }
        return r2dbcEntityTemplate.select(PermissionColumnRuleEntity.class)
                .matching(Query.query(criteria))
                .all();
    }

    private Mono<PermissionColumnPreviewView> build(ColumnScopeResolver.UserSubjects subjects,
                                                    PermissionColumnPreviewView.Subjects profile,
                                                    SubjectNames names,
                                                    List<PermissionColumnRuleEntity> entities,
                                                    Long pageIdFilter) {
        PermissionColumnPreviewView view = new PermissionColumnPreviewView();
        view.setUserId(subjects.userId());
        view.setUsername(subjects.username());
        view.setAdmin(subjects.admin());
        view.setSubjects(profile);
        if (entities.isEmpty()) {
            view.setItems(List.of());
            return Mono.just(view);
        }
        return buildItems(subjects, names, entities, pageIdFilter, view);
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
     * 命中主体 id → 名称翻译表（角色/部门/岗位/用户）：规则行里出现过的主体 id 一次查齐（非阻塞，
     * 不在链路里 {@code block()}），命中原因据此翻译；查不到的 id 由 {@link #toHit} 回退成"id 原样"。
     */
    private Mono<SubjectNames> loadSubjectNames(ColumnScopeResolver.UserSubjects subjects,
                                                List<PermissionColumnRuleEntity> entities) {
        Set<Long> roleIds = new HashSet<>();
        Set<Long> deptIds = new HashSet<>();
        Set<Long> postIds = new HashSet<>();
        Set<Long> userIds = new HashSet<>();
        List<ColumnScopeResolver.ParsedRule> rules = entities.stream()
                .map(columnScopeResolver::parseRule)
                .toList();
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

    /**
     * 逐 (页面, 组) 出卡（D16）：页面全集 = 规则行里出现的页面 id；每组 = 该页派生组 ∪ 该页规则行里的组
     * （后者不在派生集合内即孤儿组）；组内命中规则 = 该组规则行与用户主体的匹配明细。
     */
    private Mono<PermissionColumnPreviewView> buildItems(ColumnScopeResolver.UserSubjects subjects,
                                                         SubjectNames names,
                                                         List<PermissionColumnRuleEntity> entities,
                                                         Long pageIdFilter,
                                                         PermissionColumnPreviewView view) {
        Map<Long, Map<String, List<ColumnScopeResolver.ParsedRule>>> rulesByPageGroup = new TreeMap<>();
        for (PermissionColumnRuleEntity entity : entities) {
            rulesByPageGroup.computeIfAbsent(entity.getMenuId(), key -> new TreeMap<>())
                    .computeIfAbsent(bucketKey(entity.getEntityGroup()), key -> new ArrayList<>())
                    .add(columnScopeResolver.parseRule(entity));
        }
        Set<Long> pageIds = new LinkedHashSet<>(rulesByPageGroup.keySet());
        return Flux.fromIterable(pageIds)
                .concatMap(pageId -> Mono.zip(entityGroupResolver.entityGroups(pageId),
                                columnScopeResolver.loadMenusByIds(Set.of(pageId)))
                        .flatMap(tuple -> {
                            SysMenuEntity page = tuple.getT2().get(pageId);
                            Map<String, Set<String>> apisByGroup = new LinkedHashMap<>();
                            Set<String> derivedGroups = new TreeSet<>();
                            Set<String> effectiveGroups = new TreeSet<>();
                            tuple.getT1().forEach(pageGroup -> {
                                derivedGroups.add(pageGroup.entityGroup());
                                apisByGroup.put(pageGroup.entityGroup(), pageGroup.apis());
                                // 运行期"组是否可达"的口径与 ColumnScopeResolver.buildPageCache 完全一致：
                                // 它用 apiGroupIndex.values() 当派生组集合，而 C-1 的 apiGroupIndex 不收录无 api 的按钮，
                                // 所以"组派生得出但一个接口都没登记"在运行期等同孤儿组（fail-open 不剔列）。
                                if (!pageGroup.apis().isEmpty()) {
                                    effectiveGroups.add(pageGroup.entityGroup());
                                }
                            });
                            Map<String, List<ColumnScopeResolver.ParsedRule>> rulesByGroup =
                                    rulesByPageGroup.getOrDefault(pageId, Map.of());
                            Set<String> groups = new TreeSet<>(derivedGroups);
                            groups.addAll(rulesByGroup.keySet());
                            return Flux.fromIterable(groups)
                                    .concatMap(group -> groupItem(subjects, names, pageId, page, group, effectiveGroups,
                                            apisByGroup.getOrDefault(group, Set.of()),
                                            rulesByGroup.getOrDefault(group, List.of())))
                                    .collectList();
                        }))
                .collectList()
                .map(perPage -> {
                    List<PermissionColumnPreviewView.Item> items = perPage.stream()
                            .flatMap(List::stream)
                            .collect(Collectors.toCollection(ArrayList::new));
                    // 排序：页面 id 升序 → 组名升序（显式比较器，避免 null 与泛型推断歧义）
                    items.sort((left, right) -> {
                        int byPage = Long.compare(nullToMin(left.getMenuId()), nullToMin(right.getMenuId()));
                        return byPage != 0 ? byPage
                                : String.valueOf(left.getEntityGroup()).compareTo(String.valueOf(right.getEntityGroup()));
                    });
                    view.setItems(items);
                    return view;
                });
    }

    private static long nullToMin(Long value) {
        return value == null ? Long.MIN_VALUE : value;
    }

    /**
     * 一张 (页面, 组) 卡片：命中明细在本方法内算（主体 id 已翻译为名称），
     * <b>并集结果一律走运行期链路</b>（见类注释"与运行期同一套组口径"），本方法不自建第二份合并口径。
     *
     * @param effectiveGroups 运行期可达的组集合（= {@code apiGroupIndex.values()} 的同义口径，
     *                        见 {@code buildItems}）；孤儿组判定与 {@code buildPageCache} 用同一份集合、同一个 C-1 方法
     */
    private Mono<PermissionColumnPreviewView.Item> groupItem(ColumnScopeResolver.UserSubjects subjects,
                                                             SubjectNames names, Long pageId, SysMenuEntity page,
                                                             String entityGroup, Set<String> effectiveGroups,
                                                             Set<String> apis,
                                                             List<ColumnScopeResolver.ParsedRule> rules) {
        PermissionColumnPreviewView.Item item = new PermissionColumnPreviewView.Item();
        item.setMenuId(pageId);
        item.setMenuName(page == null ? "" : page.getName());
        item.setEntityGroup(entityGroup);
        item.setOwnEndpoints(apis.stream().sorted().toList());
        // 孤儿组判定与运行期 buildPageCache 同一份入参（该页"有接口可命中"的组集合）+ 同一个方法（C-1 isOrphanGroup）
        item.setOrphan(entityGroupResolver.isOrphanGroup(entityGroup, effectiveGroups));
        item.setExempt(subjects.admin());
        item.setHits(rules.stream()
                .filter(rule -> columnScopeResolver.matches(rule, subjects))
                .sorted(Comparator.comparing(ColumnScopeResolver.ParsedRule::id))
                .map(rule -> toHit(rule, subjects, names))
                .toList());
        String probeApi = apis.stream().sorted().findFirst().orElse(null);
        if (probeApi == null) {
            // 该组在本页没有登记任何接口（孤儿组 / entity_group 空白的历史行）：
            // 运行期 api 定位不到组 = fail-open ALL（D9），预览按同一口径给出，不另算一份
            item.setMergedAll(true);
            item.setMergedFields(List.of());
            return Mono.just(item);
        }
        return columnScopeResolver.resolve(subjects, pageId, probeApi)
                .map(resolved -> {
                    item.setMergedAll(resolved.isAll());
                    item.setMergedFields(toFieldItems(resolved));
                    return item;
                });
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

    /**
     * 分桶键：规范化后的组名；{@code entity_group} 空白/畸形（DDL {@code DEFAULT ''} 历史行）归空串桶，
     * 与 {@code ColumnScopeResolver.buildPageCache} 的忽略口径一致（运行期不生效，预览里看得见）。
     */
    private static String bucketKey(String entityGroup) {
        try {
            return PermissionColumnRuleBasicInfo.requireGroup(entityGroup);
        } catch (PermissionColumnEntityGroupInvalidException ex) {
            return "";
        }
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
