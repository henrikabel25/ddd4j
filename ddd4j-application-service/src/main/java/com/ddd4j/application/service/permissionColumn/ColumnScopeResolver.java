package com.ddd4j.application.service.permissionColumn;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ddd4j.application.service.permissionMenu.MenuScopeValidator;
import com.ddd4j.domain.auth.ReactiveSecurityUtils;
import com.ddd4j.domain.permissionColumn.ColumnRuleAction;
import com.ddd4j.domain.permissionColumn.PermissionColumnRuleBasicInfo;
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
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 列级范围解析（Permission 上下文 OHS，核心子域 2 + 支撑子域 12）。
 * <p><b>坐标 = 页面 × 实体组（D1/D4/D18）</b>：{@code (userId, pageMenuId)} 一次解析出该页面
 * <b>各个实体组</b>的白名单（页面级缓存 {@link ColumnScopePageCache}：{@code apiGroupIndex} + {@code byGroup}）；
 * 运行期拿请求 api 只做一件事——在本页 {@code apiGroupIndex} 里定位它属于哪个组，然后取该组结果。
 * <b>api 不再是定位按钮的坐标</b>（D4 取代旧 D4），也不再需要靠后缀推断。
 *
 * <h2>规则来源</h2>
 * 取 {@code permission_column} 里 {@code menu_id = 页面 id} 的规则行（DDL D2 后菜单坐标即页面），
 * 按 {@code entity_group} 分桶，再与用户主体匹配（匹配口径见 {@link #matches}：角色交集 / 直属 dept 精确相等 /
 * 部门以及以下按祖先链 / 岗位交集 / 用户 id，<b>行内五列"或"</b>），命中规则的 {@code field_rules} <b>取并集</b>（V5/V7）。
 *
 * <h2>判定表</h2>
 * <ul>
 *   <li>ADMIN 豁免 = ALL（V14/V25）。该短路排在<b>任何菜单门禁之前</b>，与行侧 {@code RowScopeResolver} 首行同源；
 *       {@link MenuScopeValidator#validate(Long)} 对 ADMIN 判 {@code false}，所以列侧只用它的
 *       {@link MenuScopeValidator#isPageNode(Long)}（节点类型是客观事实，不含角色语义）。</li>
 *   <li>页面无规则 / 某组无规则 / 用户不命中该组任何规则 = 该组 ALL（fail-open，D9/V1/V2）。</li>
 *   <li>命中规则但并集为空 = <b>无任何可见字段</b>（{@code all=false} + 空集，V4/V9）。
 *       与上一条在代码里靠 {@code all} 位区分：{@link #merge} 无命中返回 {@link ColumnScopeResult#all()}
 *       （{@code all=true}），有命中而白名单为空返回 {@link ColumnScopeResult#of}（{@code all=false}）。</li>
 *   <li>api 不属于本页（跨页共享接口，E7）/ api 定位不到组 / api 规范化不出 = ALL
 *       —— 这就是 D5 的共享接口豁免与 V16 的 fail-open，同一个判定点，下拉/树/选择器与权限控制台自举安全（V12/V13）。</li>
 *   <li>非法或缺失 {@code pageMenuId} → <b>D7 列侧兜底</b>：{@link EntityGroupResolver#resolveByApi(String)}
 *       按 api 反查真实所属 {@code (页面, 组)} 再解析（E3 单值可行）；反查不到唯一归属才 fail-open ALL。
 *       列侧<b>不</b>套用行侧那套 fail-closed（那是决策 9 在 {@code RowScopeResolver} 入口的行为，§10.3 口径分列）。
 *       反查发生在拼缓存键<b>之前</b>，伪造的按钮/目录 id 不会污染 {@code col:scope:*}。</li>
 *   <li>规则行的 {@code entity_group} 不在本页派生组集合内 = 孤儿组（权限码被改动，D3）→ 该规则运行期一律忽略
 *       = fail-open（D9 同口径）；{@code entity_group} 为 NULL/空白（DDL {@code DEFAULT ''} 历史行）同样忽略。</li>
 *   <li>解析链路任何异常 = ALL（D5/D9/V16，{@link #resolve(Long, String)} 收口）。</li>
 * </ul>
 *
 * <h2>已废除的旧口径（D8，本类不再出现）</h2>
 * 删除 {@code endsWith(":create"/":update"/":index")} 判定、{@code findFirst()} 取兄弟按钮、
 * create→update→index 兜底链（旧 V6 与 BUG-C4 那套追加规则）。废除后不会退回"写路径看不到规则"的老 bug：
 * 同一实体的 index/create/update/recycle 按钮按权限码前两段落在<b>同一个组</b>，
 * 组白名单只有一份，读路径与写路径天然同口径（D10），V16/V19 由坐标本身保证，而不是靠兜底链猜按钮。
 *
 * <h2>缓存（D14）</h2>
 * key {@code col:scope:{userId}:{pageMenuId}}、TTL 30min、失效面（规则保存 / 菜单 / 角色 / 部门 / 岗位 / 用户级联
 * 统一 {@code col:scope:*}）全部不变；只有值结构从 {@code byApi} 换成 {@code apiGroupIndex} + {@code byGroup}。
 * 旧形态值安全丢弃：形态检查不通过就当未命中，回源重算并覆盖该键，不抛异常（详见 {@link ColumnScopePageCache}）。
 *
 * <h2>公开签名（批 4 消费方依赖，勿改）</h2>
 * {@link #resolve(Long, String)}（旧页面坐标入口，读侧见 {@link ColumnScopeRequestFilter}）、
 * {@link #resolveWrite(Class, ColumnRuleAction)}（F5 写侧入口，{@code ColumnScopeWriteGuard} 按 (数据类, 动作) 取屏蔽集）、
 * {@link #resolve(UserSubjects, Long, String)}（{@code PermissionColumnPreviewService}）、
 * {@link #loadSubjects(Long)}、{@link #matches(ParsedRule, UserSubjects)}、{@link #merge(List)}、
 * {@link #parseRule(PermissionColumnRuleEntity)}、{@link #loadRulesByMenuIds(List)}、
 * {@link #loadMenusByIds(Set)}、{@link #normalizeApi(String)} 以及 {@link UserSubjects}/{@link ParsedRule}。
 * 其中 {@link #normalizeApi(String)} 只做一行委托（单一入口收敛到 {@link EntityGroupResolver#normalizeApi(String)}）。
 */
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

    private final EntityGroupResolver entityGroupResolver;

    private final MenuScopeValidator menuScopeValidator;

    /**
     * 授权主体快照：用户 id/用户名 + 全部角色（id 与 code）+ 直属部门 id + <b>部门祖先链</b>（含直属部门自己）
     * + 任职岗位 id + 是否 ADMIN。
     * <p>{@code deptAncestorIds} 只为「部门以及以下」这一维服务（D25）：规则里 {@code dept_tree_ids} 存的是
     * <b>父部门</b>，"这个父部门管不管得到这个人" 等价于 "这个人直属部门的祖先链里有没有这个父部门" ——
     * 沿祖先上溯比沿子部门下展开便宜，且成本与部门总数无关。
     */
    public record UserSubjects(Long userId, String username, List<Long> roleIds, List<String> roleCodes,
                               Long deptId, List<Long> deptAncestorIds, List<Long> postIds, boolean admin) {

        /** 直属部门及其全部祖先部门 id（含自身）；没有部门时为空。 */
        public List<Long> deptAncestorIds() {
            return deptAncestorIds == null ? List.of() : deptAncestorIds;
        }
    }

    /**
     * 解析后的规则行：五个主体列（角色 / 部门 / 部门以及以下 / 岗位 / 人员）与 field_rules 均已从 JSON 列解析为集合。
     * <p>{@code menuId} 的语义随 D1 变为<b>页面</b>菜单 id（menu_type=2）；实体组不在本记录里，
     * 由 {@link PermissionColumnRuleEntity#getEntityGroup()} 在分桶时读取（保持本 record 签名不变，批 4 零改动）。
     */
    public record ParsedRule(Long id, Long menuId, List<Long> roleIds, List<Long> deptIds,
                             List<Long> deptTreeIds, List<Long> postIds, List<Long> userIds,
                             List<FieldRule> fieldRules) {

        public List<Long> deptTreeIds() {
            return deptTreeIds == null ? List.of() : deptTreeIds;
        }
    }

    /**
     * 老白名单条目（{@code field_rules} 列的 JSON 元素）：黑名单改造里这条读路径整体随
     * F3 序列化层退场（任务表序号 6），故类型就地保留，不再挂在已改造成新坐标的领域值对象上。
     */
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

    /**
     * 本次请求解析出的页面坐标：页面 id + 可选的组覆盖。
     * {@code group} 非空只出现在 D7 反查兜底（{@code api} 的归属组由 {@code sys_menu} 直接给出，不再查本页索引）。
     */
    private record PageTarget(Long pageId, String group) {
    }

    /**
     * 解析当前登录用户在指定页面/接口下的可见字段（带缓存）。
     * 运行时读/写路径入口：任何解析异常一律 fail-open 返回 ALL（D5/D9/V16）。
     */
    public Mono<ColumnScopeResult> resolve(Long pageMenuId, String apiPath) {
        return ReactiveSecurityUtils.getCurrentUser()
                .flatMap(authUser -> loadSubjects(authUser.getUserId().value())
                        .flatMap(subjects -> resolve(subjects, pageMenuId, apiPath)))
                .defaultIfEmpty(ColumnScopeResult.all())
                .onErrorResume(e -> {
                    log.warn("column scope resolve failed, fail-open ALL: {}", e.getMessage());
                    return Mono.just(ColumnScopeResult.all());
                });
    }

    /**
     * 解析指定主体快照在指定页面/接口下的可见字段（带缓存，供生效预览复用）。
     * <p>顺序即口径：ADMIN 短路 → 定位页面坐标（必要时 D7 反查）→ 页面级缓存 → api 定位组 → 取该组结果。
     */
    public Mono<ColumnScopeResult> resolve(UserSubjects subjects, Long pageMenuId, String apiPath) {
        if (subjects == null || subjects.admin()) {
            return Mono.just(ColumnScopeResult.all());
        }
        String api = normalizeApi(apiPath);
        return resolveTarget(pageMenuId, api)
                .flatMap(target -> resolveWithCache(subjects, target, api))
                .defaultIfEmpty(ColumnScopeResult.all())
                .onErrorResume(e -> {
                    log.warn("column scope resolve failed, fail-open ALL: userId={}, pageMenuId={}, cause={}",
                            subjects.userId(), pageMenuId, e.getMessage());
                    return Mono.just(ColumnScopeResult.all());
                });
    }

    /**
     * 加载授权主体快照：用户（直属部门 + 部门祖先链）+ 全部有效角色 + 任职岗位；ADMIN 角色标记豁免。
     */
    public Mono<UserSubjects> loadSubjects(Long userId) {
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

    /**
     * 部门祖先链（含自身）：从直属部门沿 {@code parent_id} 上溯到根。{@code sys_dept} 没有 tree_path，
     * 只能在内存里跳；{@code !chain.contains(cursor)} 是防脏数据里父级成环（自指或互指）导致死循环。
     */
    private static List<Long> deptAncestorChain(Long deptId, Map<Long, Long> parentByDeptId) {
        List<Long> chain = new ArrayList<>();
        Long cursor = deptId;
        while (cursor != null && cursor != 0L && !chain.contains(cursor)) {
            chain.add(cursor);
            cursor = parentByDeptId.get(cursor);
        }
        return chain;
    }

    /**
     * 主体匹配：规则行内五列"或"关系，任一维度命中即匹配。
     * <p>部门两维口径不同（D13 + D25）：{@code dept_ids}「部门」= 与用户<b>直属部门精确相等</b>，不递归；
     * {@code dept_tree_ids}「部门以及以下」= 命中用户直属部门的<b>祖先链（含自身）</b>即为命中，因此配父部门
     * 就能盖到子部门的人。岗位仍不展开子岗位。
     */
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

    /**
     * 合并命中规则：无命中 = ALL（fail-open，V1/V2）；否则 field_rules 的 key 取并集
     * （并集为空 = 无任何可见字段，V4/V9，与"无命中"靠 {@code all} 位严格区分）。
     * 供运行时解析与生效预览复用。
     */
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

    /**
     * 解析规则行 JSON 列（NULL/空白 = 空集合）。实体组不在返回记录里，分桶时直接读实体的 {@code entityGroup}。
     */
    public ParsedRule parseRule(PermissionColumnRuleEntity entity) {
        return new ParsedRule(entity.getId(), entity.getMenuId(), parseIds(entity.getRoleIds()),
                parseIds(entity.getDeptIds()), parseIds(entity.getDeptTreeIds()),
                parseIds(entity.getPostIds()), parseIds(entity.getUserIds()),
                parseFieldRules(entity.getFieldRules()));
    }

    /**
     * api 路径规范化：单一实现已收敛到 {@link EntityGroupResolver#normalizeApi(String)}（批 3 收敛项），
     * 本方法仅保留为既有消费方（{@code PermissionColumnPreviewService} 一类页面坐标调用方）的兼容入口
     * —— F5 写侧换坐标后不再需要规范化 api（{@code ColumnScopeWriteGuard} 已不用它）。
     */
    public String normalizeApi(String apiPath) {
        return EntityGroupResolver.normalizeApi(apiPath);
    }

    /**
     * 页面级解析（D14 新值结构）：本页派生的 {@code api → 组} 索引 + 逐组白名单。
     * <p>规则只按<b>页面 id</b> 取（不再遍历按钮取规则），组名来自规则行的 {@code entity_group}；
     * 输出对<b>每个派生组</b>都建一条结果（无规则/不命中即 ALL），使运行期"api → 组 → 结果"是一次纯查表。
     */
    private Mono<ColumnScopePageCache> loadPageScopes(UserSubjects subjects, Long pageMenuId) {
        return entityGroupResolver.apiGroupIndex(pageMenuId)
                .flatMap(apiGroupIndex -> {
                    Set<String> derivedGroups = new TreeSet<>(apiGroupIndex.values());
                    if (derivedGroups.isEmpty()) {
                        return Mono.just(new ColumnScopePageCache(Map.of(), Map.of()));
                    }
                    return permissionColumnRuleRepository.findByMenuIdInAndDeleteStatus(List.of(pageMenuId), false)
                            .collectList()
                            .map(entities -> buildPageCache(subjects, apiGroupIndex, derivedGroups, entities));
                });
    }

    private ColumnScopePageCache buildPageCache(UserSubjects subjects, Map<String, String> apiGroupIndex,
                                                Set<String> derivedGroups,
                                                List<PermissionColumnRuleEntity> entities) {
        Map<String, List<ParsedRule>> rulesByGroup = new TreeMap<>();
        for (PermissionColumnRuleEntity entity : entities) {
            String group = normalizeGroup(entity.getEntityGroup());
            if (group == null || entityGroupResolver.isOrphanGroup(group, derivedGroups)) {
                // 孤儿组（D3）/ entity_group 为空的历史行（DDL DEFAULT ''）：运行期 fail-open（D9），不参与任何组的并集
                log.debug("页面 {} 的规则 {} 归属实体组 {}（不在本页派生组集合中），按孤儿组忽略",
                        entity.getMenuId(), entity.getId(), group);
                continue;
            }
            rulesByGroup.computeIfAbsent(group, key -> new ArrayList<>()).add(parseRule(entity));
        }
        Map<String, ColumnScopeResult> byGroup = new LinkedHashMap<>();
        for (String group : derivedGroups) {
            List<ParsedRule> hits = rulesByGroup.getOrDefault(group, List.of()).stream()
                    .filter(rule -> matches(rule, subjects))
                    .toList();
            byGroup.put(group, merge(hits));
        }
        return new ColumnScopePageCache(new LinkedHashMap<>(apiGroupIndex), byGroup);
    }

    /**
     * 页面坐标定位：menuId 是存活页面就直接用它（此时 api 不属于本页 = D5 豁免，不反查，
     * 否则跨页共享接口会被"接口所属页面"的规则剔坏，E7/V12/V13）；
     * 缺失或非页面节点才走 D7 反查；反查不到唯一归属返回空 Mono（调用方 fail-open ALL）。
     */
    private Mono<PageTarget> resolveTarget(Long pageMenuId, String api) {
        if (pageMenuId == null) {
            return targetFromApi(api);
        }
        return menuScopeValidator.isPageNode(pageMenuId)
                .flatMap(isPageNode -> isPageNode
                        ? Mono.just(new PageTarget(pageMenuId, null))
                        : targetFromApi(api));
    }

    private Mono<PageTarget> targetFromApi(String api) {
        return entityGroupResolver.resolveByApi(api)
                .map(owner -> {
                    log.debug("pageMenuId 非法或缺失，按 api {} 反查页面 {} 实体组 {} 解析（D7）",
                            api, owner.pageId(), owner.entityGroup());
                    return new PageTarget(owner.pageId(), owner.entityGroup());
                });
    }

    /**
     * 页面级缓存读取 + 旧值兼容：形态不合规（旧 {@code byApi} 值、或新字段为 null）一律按<b>缓存未命中</b>处理，
     * 回源重算并覆盖该键；覆盖失败也只影响性能，不影响本次结果。
     */
    private Mono<ColumnScopeResult> resolveWithCache(UserSubjects subjects, PageTarget target, String api) {
        String key = CACHE_KEY_PREFIX + subjects.userId() + ":" + target.pageId();
        return reactiveRedisCacheHelper.getOrLoad(key, ColumnScopePageCache.class, CACHE_TTL,
                        () -> loadPageScopes(subjects, target.pageId()))
                .flatMap(cache -> isCurrentShape(cache)
                        ? Mono.just(selectGroup(cache, target, api))
                        : reloadAfterStaleCache(key, subjects, target, api));
    }

    private Mono<ColumnScopeResult> reloadAfterStaleCache(String key, UserSubjects subjects, PageTarget target,
                                                          String api) {
        log.warn("缓存 {} 的值不是当前形态（旧 byApi 值或字段缺失），按缓存未命中回源重算并覆盖", key);
        return loadPageScopes(subjects, target.pageId())
                .flatMap(fresh -> reactiveRedisCacheHelper.setCache(key, fresh, CACHE_TTL)
                        .thenReturn(selectGroup(fresh, target, api))
                        .onErrorResume(e -> {
                            log.warn("回算结果写回缓存失败，本次仍返回回算结果：key={}, cause={}", key, e.getMessage());
                            return Mono.just(selectGroup(fresh, target, api));
                        }));
    }

    private static boolean isCurrentShape(ColumnScopePageCache cache) {
        return cache != null && cache.getApiGroupIndex() != null && cache.getByGroup() != null;
    }

    /**
     * api → 实体组 → 该组结果；定位不到组（含共享接口豁免、api 为空、孤儿组）一律 ALL（D5/D9/V16）。
     */
    private static ColumnScopeResult selectGroup(ColumnScopePageCache cache, PageTarget target, String api) {
        String group = target.group();
        if (group == null) {
            group = api == null ? null : cache.getApiGroupIndex().get(api);
        }
        if (group == null) {
            return ColumnScopeResult.all();
        }
        ColumnScopeResult result = cache.getByGroup().get(group);
        return result != null ? result : ColumnScopeResult.all();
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

    /**
     * 实体组名规范化：trim 后空白视为"未配组"（DDL {@code entity_group DEFAULT ''} 的历史行），返回 null。
     * 比较一律精确相等（{@code gen:column} 与 {@code gen:columns} 是两组，禁止 contains/前缀）。
     */
    private static String normalizeGroup(String entityGroup) {
        if (entityGroup == null) {
            return null;
        }
        String group = entityGroup.trim();
        return group.isEmpty() ? null : group;
    }

    /**
     * 收集页面全部规则（按页面 id 分组），供生效预览/配置台按页面组装卡片。
     */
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

    /**
     * 按 id 逐条加载菜单节点（供生效预览翻译名称/api/权限码）。
     */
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

    // ================================================================== 黑名单读侧（序号 6 / F3 生效点①）

    /**
     * 当前登录请求在这些数据类上的屏蔽集（序列化层与请求过滤器用的入口）。
     * <p>任何异常/未登录 → {@link ColumnScope#none()}（全部可见）：C-3 的口径，列权限算不出来
     * 绝不能把业务接口打成 500 或打成空字段。
     */
    public Mono<ColumnScope> resolveRead(Set<String> classNames) {
        if (classNames == null || classNames.isEmpty()) {
            return Mono.just(ColumnScope.none());
        }
        return ReactiveSecurityUtils.getCurrentUser()
                .flatMap(authUser -> loadSubjects(authUser.getUserId().value())
                        .flatMap(subjects -> resolveRead(subjects, classNames)))
                .defaultIfEmpty(ColumnScope.none())
                .onErrorResume(e -> {
                    log.warn("列权限读侧解析失败，本次全部可见（fail-open，C-3）：classes={}, cause={}",
                            classNames, e.getMessage());
                    return Mono.just(ColumnScope.none());
                });
    }

    /**
     * 指定主体快照在若干数据类上的屏蔽集（生效预览也走这里，保证与运行期同一份判定）。
     * <p>顺序即口径：ADMIN 短路 → 逐类取组内命中规则的 {@code excluded_fields} 并集 → 组装作用域。
     */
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
                    log.warn("列权限读侧解析失败，本次全部可见（fail-open，C-3）：userId={}, classes={}, cause={}",
                            subjects.userId(), classNames, e.getMessage());
                    return Mono.just(ColumnScope.none());
                });
    }

    /**
     * 单类屏蔽集，按 {@value #CACHE_KEY_PREFIX}{userId}:{类名} 缓存（key 粒度随坐标从"页面"改成"数据类"）。
     * <p>缓存值形态与旧的页面级 {@link ColumnScopePageCache} 不同，键也不同（旧键尾段是数字页面 id），
     * 不会互相误读；旧键自然过期即可，不做清理。
     */
    private Mono<Set<String>> excludedFields(UserSubjects subjects, String className, ColumnRuleAction action) {
        // 键尾段带动作：同一个类在 READ / CREATE / UPDATE 上是三条不同规则，共用一键会让写侧读到读侧的屏蔽集。
        String key = CACHE_KEY_PREFIX + subjects.userId() + ":" + className + ":" + action.name();
        return reactiveRedisCacheHelper.getOrLoad(key, ColumnScopeExclusions.class, CACHE_TTL,
                        () -> loadExclusions(subjects, className, action).map(ColumnScopeExclusions::of))
                .map(stored -> stored == null || stored.getExcludedFields() == null
                        ? Set.<String>of()
                        : new LinkedHashSet<>(stored.getExcludedFields()))
                .switchIfEmpty(Mono.just(Set.of()));
    }

    /**
     * 取该类在指定动作（READ / CREATE / UPDATE）上的规则行，命中主体的那些把 {@code excluded_fields} 取并集。
     * <p><b>命中口径见 {@link #matches}</b>：行内主体各列"或"关系——角色交集 / 直属部门精确相等 /
     * 部门以及以下按用户直属部门的祖先链（D25，配父部门即盖到子部门的人）/ 岗位交集 / 用户 id 相等。
     * <p>无命中 / 命中但黑名单为空 = 不屏蔽任何字段（D20：黑名单语义下"没命中"和"命中但没叉字段"是同一件事）。
     */
    private Mono<List<String>> loadExclusions(UserSubjects subjects, String className, ColumnRuleAction action) {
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

    /**
     * 主体匹配沿用 {@link #matches(ParsedRule, UserSubjects)} 同一份判法（角色交集 / 直属部门精确相等 /
     * 部门以及以下按祖先链 / 岗位交集 / 用户 id，行内各列"或"），不分叉出第二套。
     */
    private boolean matchesSubjects(ParsedRule rule, UserSubjects subjects) {
        return matches(rule, subjects);
    }

    /**
     * 生效预览用：把某条规则行的黑名单字段名取出来（与运行期 {@link #loadExclusions} 用同一个解析函数，
     * 预览因此不可能报出运行期不存在的屏蔽列）。
     */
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

    /**
     * 写侧入口（序号 7 / F5 生效点②）：当前登录用户在<b>某个 Command 类的某个动作</b>上被屏蔽的字段名。
     * <p>与读侧 {@link #resolveRead(Set)} 同一份规则装载与主体匹配，只有动作不同 —— 分叉出第二套判法
     * 必然出现"读看不见但写得出去"或反之。
     * <p>口径照 C-3：未登录 / 解析异常 / ADMIN 短路 → 空集（不改写命令）。
     */
    public Mono<Set<String>> resolveWrite(Class<?> commandType, ColumnRuleAction action) {
        if (commandType == null || action == null) {
            return Mono.just(Set.of());
        }
        return ReactiveSecurityUtils.getCurrentUser()
                .flatMap(authUser -> loadSubjects(authUser.getUserId().value())
                        .flatMap(subjects -> resolveWrite(subjects, commandType, action)))
                .defaultIfEmpty(Set.of())
                .onErrorResume(e -> {
                    log.warn("列权限写侧解析失败，本次不改写命令（fail-open，C-3）：command={}, action={}, cause={}",
                            commandType.getName(), action, e.getMessage());
                    return Mono.just(Set.of());
                });
    }

    /**
     * 指定主体快照在某个 Command 类上的屏蔽字段集（生效预览与单测用的重载）。
     */
    public Mono<Set<String>> resolveWrite(UserSubjects subjects, Class<?> commandType, ColumnRuleAction action) {
        if (subjects == null || commandType == null || action == null || subjects.admin()) {
            return Mono.just(Set.of());
        }
        return excludedFields(subjects, commandType.getName(), action)
                .onErrorResume(e -> {
                    log.warn("列权限写侧解析失败，本次不改写命令（fail-open，C-3）：userId={}, command={}, action={}, cause={}",
                            subjects.userId(), commandType.getName(), action, e.getMessage());
                    return Mono.just(Set.of());
                });
    }

    /**
     * 缓存值：某个用户在某个数据类上被屏蔽的字段名列表。
     * <p>留一个包装类而不是直接缓存 {@code List<String>}，是为了让形态检查有处可查
     * （{@link ReactiveRedisCacheHelper#getOrLoad} 反序列化失败会当未命中回源）。
     */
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
