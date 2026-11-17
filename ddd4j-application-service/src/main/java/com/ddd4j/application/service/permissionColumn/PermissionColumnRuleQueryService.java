package com.ddd4j.application.service.permissionColumn;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ddd4j.application.service.permissionColumn.dto.*;
import com.ddd4j.domain.permissionColumn.PermissionColumnRuleBasicInfo;
import com.ddd4j.domain.permissionColumn.exception.PermissionColumnEntityGroupInvalidException;
import com.ddd4j.domain.permissionColumn.exception.PermissionColumnMenuIdNullException;
import com.ddd4j.domain.util.PageResponse;
import com.ddd4j.infrastructure.persistence.entity.PermissionColumnRuleEntity;
import com.ddd4j.infrastructure.persistence.entity.SysMenuEntity;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.r2dbc.core.R2dbcEntityTemplate;
import org.springframework.data.relational.core.query.Criteria;
import org.springframework.data.relational.core.query.Query;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Predicate;

/**
 * 列权限规则读模型（契约 C-5，子域 1 页面列规则配置 + 子域 8 字段候选组装）。读路径直查库，不穿领域对象。
 *
 * <h2>坐标 = 页面 × 实体组（D1/D18）</h2>
 * {@code ruleConsole(pageId)} 返回<b>逐组</b>结构：每组一份卡片（既有规则 + 该组本页接口面 {@code ownEndpoints}
 * + 置灰锁定字段 {@code lockedFields} + 元数据候选 {@code metaCandidates} + 孤儿组标记 {@code orphan}
 * + 该组集合版本戳 {@code version}）。顶层不再有整页规则数组与整页版本戳（乐观锁粒度已随 D15 降到 (页面,组)）。
 *
 * <h2>字段候选（D12）</h2>
 * {@link #fieldCandidates(Long, String)} = 元数据候选 ∪ 结构字段 ∪ 必填字段，另附 {@code listApis}
 * （该组本页<b>主列表接口</b>，前端探测一次取 key 并入候选）。
 * <b>写接口不再被探测</b> —— 这正是用户实测"解析字段报错"（E5/E6/V17）的根因修复点：
 * 旧口径按按钮自己的 api 嗅探，撞上 {@code create/update} 就报错。
 * 接口面是"登记数据 + 读语义"的集合，判定只用于<b>候选组装与排序</b>，不参与任何权限判定
 * （剔列口径在 {@code ColumnScopeResolver}，与本页接口面 {@code apiGroupIndex} 同源）。
 *
 * <h2>与运行期同一套口径</h2>
 * 组集合与接口面全部走批 2 交付的 {@link EntityGroupResolver}（C-1），锁定集与必填走 {@link FieldLockMetadata}（C-2）；
 * 本类不重复实现派生规则，也不比较组名以外的任何东西（比较一律精确相等，{@code gen:column} ≠ {@code gen:columns}）。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PermissionColumnRuleQueryService {

    private static final TypeReference<List<Long>> LONG_LIST = new TypeReference<>() {
    };

    private static final TypeReference<List<PermissionColumnRuleBasicInfo.FieldRule>> FIELD_RULE_LIST = new TypeReference<>() {
    };

    /**
     * 分页列表尾段（D12"探测该组主列表接口一次"的<b>首选</b>，仅用于候选探测，<b>不参与任何权限判定</b>）：
     * 分页查询语义的读接口，前端 {@code requestClient.post(api, {pageNum:1, pageSize:1})} 必然可用。
     */
    private static final List<String> PAGE_LIST_TAILS = List.of("index", "list", "page");

    /**
     * 同组其他读接口尾段（{@code PAGE_LIST_TAILS} 一条都没有时的次选）：同样是读语义，
     * 但响应未必是分页对象（{@code tree}/{@code all}）或需要额外入参（{@code query*}），
     * 前端拿它探测要按"可能失败则退化到元数据 + 手工补录"处理。
     */
    private static final List<String> SECONDARY_READ_TAILS = List.of("recycle", "tree", "all");

    /**
     * 探测优先级判定用前缀：{@code query*} / {@code get*} 读接口（如 {@code /gen/columns/queryByInfoId}，
     * 契约 C-1 点名的 D12 示例）。它们排在 {@code PAGE_LIST_TAILS} 之后、{@code SECONDARY_READ_TAILS} 之前：
     * 黑名单永远列不全，漏一条就把用户实测的"解析字段报错"（V17）带回来，故这里只列"确定是读接口"的尾段与前缀，
     * 写接口（{@code create}/{@code update}/{@code delete}/{@code wipe}/{@code restore}）永不进入。
     */
    private static final String QUERY_TAIL_PREFIX = "query";

    private static final String GET_TAIL_PREFIX = "get";

    private final R2dbcEntityTemplate r2dbcEntityTemplate;

    private final PermissionColumnRuleViewMapStruct mapStruct;

    private final ObjectMapper objectMapper;

    private final EntityGroupResolver entityGroupResolver;

    private final FieldLockMetadata fieldLockMetadata;

    /**
     * 规则控制台组合查询（C-5）：页面信息 + 该页<b>逐组</b>渲染所需的全部数据。
     * <p>组全集 = {@link EntityGroupResolver#entityGroups(Long)} 的派生组 ∪ 规则行里出现的组；
     * 后者不在派生集合内即脏坐标（D3 成因①）：仍返回其规则与版本戳（否则管理员删不掉它），
     * 但 {@code ownEndpoints} 为空、{@code orphan=true}，运行期该组 fail-open 不剔列（D9）。
     * <p>{@code orphan=true} 另有成因②：组派生得出但该组无任何已登记接口（{@code ownEndpoints} 为空）——
     * 该组仍可保存（V30 不拒）且元数据/必填照常返回，只是运行期定位不到、不剔列；
     * 判据与 {@code ColumnScopeResolver.buildPageCache} 用的是同一份（详见 {@code groupConsole} 注释）。
     */
    public Mono<RuleConsoleView> ruleConsole(Long menuId) {
        if (menuId == null) {
            return Mono.error(new PermissionColumnMenuIdNullException());
        }
        return Mono.zip(loadPageName(menuId), entityGroupResolver.entityGroups(menuId), loadRuleRows(menuId))
                .flatMap(tuple -> {
                    RuleConsoleView view = new RuleConsoleView();
                    view.setMenuId(menuId);
                    view.setMenuName(tuple.getT1());

                    Map<String, List<PermissionColumnRuleEntity>> rowsByGroup = bucketByGroup(tuple.getT3());
                    Set<String> derivedGroups = new TreeSet<>();
                    Map<String, Set<String>> apisByGroup = new LinkedHashMap<>();
                    tuple.getT2().forEach(pageGroup -> {
                        derivedGroups.add(pageGroup.entityGroup());
                        apisByGroup.put(pageGroup.entityGroup(), pageGroup.apis());
                    });

                    Set<String> allGroups = new TreeSet<>(derivedGroups);
                    allGroups.addAll(rowsByGroup.keySet());

                    // 派生组集合含 apis 为空的情况（按钮有权限码但未登记接口）：该组运行期定位不到、不剔列，
                    // ownEndpoints/listApis 原样返回空数组，配置台据此提示（口径与 D3 保存校验同一份 entityGroups）。
                    return Flux.fromIterable(allGroups)
                            .concatMap(group -> groupConsole(menuId, group, derivedGroups.contains(group),
                                    apisByGroup.getOrDefault(group, Set.of()), rowsByGroup.getOrDefault(group, List.of())))
                            .collectList()
                            .map(groups -> {
                                view.setGroups(groups);
                                return view;
                            });
                });
    }

    /**
     * 该页实体组集合（C-5 读模型 {@code entityGroups(pageId)}）：直接透传 C-1 的派生结果
     * （{@code {entityGroup, apis}}，apis 即该组本页接口面）。空数组 = 该页无可参与列权限的按钮。
     */
    public Mono<List<EntityGroupResolver.PageGroup>> entityGroups(Long pageId) {
        return entityGroupResolver.entityGroups(pageId);
    }

    /**
     * 字段候选组装（D12，C-5 读模型 {@code fieldCandidates(pageId, group)}）。
     * <p>服务端能确定的部分在这里给全：元数据候选（D12 第一优先级）∪ 结构字段（D6）∪ 必填字段（D11）；
     * "探测该组主列表接口一次"由前端用返回的 {@code listApis} 执行（本服务不自行发起 HTTP 调用），
     * 探测到的 key 与上面的并集才是配置台完整清单 —— 元数据缺失时（16/17 组都是空）就是纯降级路径。
     */
    public Mono<FieldCandidatesView> fieldCandidates(Long pageId, String entityGroup) {
        if (pageId == null) {
            return Mono.error(new PermissionColumnMenuIdNullException());
        }
        String group = normalizedGroup(entityGroup);
        return Mono.zip(ownEndpoints(pageId, group), fieldLockMetadata.fieldCandidates(pageId, group))
                .flatMap(tuple -> {
                    FieldCandidatesView view = new FieldCandidatesView();
                    view.setPageId(pageId);
                    view.setEntityGroup(group);
                    view.setOwnEndpoints(tuple.getT1());
                    view.setListApis(listApis(tuple.getT1()));
                    view.setMetaCandidates(tuple.getT2().stream()
                            .map(candidate -> toCandidateView(candidate.key(), candidate.label()))
                            .toList());
                    return Mono.zip(fieldLockMetadata.requiredFields(pageId, group), fieldLockMetadata.lockedFields(pageId, group))
                            .map(meta -> {
                                view.setRequiredFields(sorted(meta.getT1()));
                                view.setLockedFields(sorted(meta.getT2()));
                                view.setStructFields(sorted(FieldLockMetadata.STRUCT_FIELDS));
                                view.setCandidates(mergeCandidates(view.getMetaCandidates(), view.getStructFields(),
                                        view.getRequiredFields()));
                                return view;
                            });
                });
    }

    /**
     * 该组该页必填字段（D11 读模型 {@code requiredFields(pageId, group)}）。
     */
    public Mono<List<String>> requiredFields(Long pageId, String entityGroup) {
        if (pageId == null) {
            return Mono.error(new PermissionColumnMenuIdNullException());
        }
        return fieldLockMetadata.requiredFields(pageId, normalizedGroup(entityGroup)).map(this::sorted);
    }

    /**
     * 该组该页接口面（D5 读模型 {@code ownEndpoints(pageId, group)}）：
     * 该组在本页登记的按钮 api（已 normalize），升序；不在其中即"非本页该组接口"= 运行期豁免。
     */
    public Mono<List<String>> ownEndpoints(Long pageId, String entityGroup) {
        if (pageId == null) {
            return Mono.error(new PermissionColumnMenuIdNullException());
        }
        String group = normalizedGroup(entityGroup);
        return entityGroupResolver.entityGroups(pageId)
                .map(pageGroups -> pageGroups.stream()
                        .filter(pageGroup -> group.equals(pageGroup.entityGroup()))
                        .findFirst()
                        .map(pageGroup -> new ArrayList<>(pageGroup.apis()))
                        .orElseGet(ArrayList::new))
                .map(list -> {
                    list.sort(Comparator.naturalOrder());
                    return Collections.unmodifiableList(list);
                });
    }

    public Mono<PageResponse<PermissionColumnRuleView>> index(PermissionColumnRulePageQuery query) {
        return page(query, false);
    }

    public Mono<PageResponse<PermissionColumnRuleView>> recycle(PermissionColumnRulePageQuery query) {
        return page(query, true);
    }

    private Mono<PageResponse<PermissionColumnRuleView>> page(PermissionColumnRulePageQuery query, boolean recycled) {
        Criteria criteria = Criteria.where("delete_status").is(recycled);
        if (query.getRoleIds() != null && !query.getRoleIds().isEmpty()) {
            criteria = criteria.and(Criteria.where("role_ids").is(query.getRoleIds()));
        }
        if (query.getMenuId() != null) {
            criteria = criteria.and(Criteria.where("menu_id").is(query.getMenuId()));
        }
        if (query.getEntityGroup() != null && !query.getEntityGroup().isBlank()) {
            criteria = criteria.and(Criteria.where("entity_group").is(query.getEntityGroup()));
        }
        if (query.getDeptIds() != null && !query.getDeptIds().isEmpty()) {
            criteria = criteria.and(Criteria.where("dept_ids").is(query.getDeptIds()));
        }
        if (query.getPostIds() != null && !query.getPostIds().isEmpty()) {
            criteria = criteria.and(Criteria.where("post_ids").is(query.getPostIds()));
        }
        if (query.getUserIds() != null && !query.getUserIds().isEmpty()) {
            criteria = criteria.and(Criteria.where("user_ids").is(query.getUserIds()));
        }
        if (query.getFieldRules() != null && !query.getFieldRules().isEmpty()) {
            criteria = criteria.and(Criteria.where("field_rules").is(query.getFieldRules()));
        }
        Query qry = Query.query(criteria)
                .limit(query.getPageSize())
                .offset((long) (query.getPageNum() - 1) * query.getPageSize());
        Mono<List<PermissionColumnRuleView>> list = r2dbcEntityTemplate.select(PermissionColumnRuleEntity.class).matching(qry).all().collectList().map(mapStruct::toViews);
        Mono<Long> count = r2dbcEntityTemplate.count(Query.query(criteria), PermissionColumnRuleEntity.class);
        return Mono.zip(list, count).map(tuple -> new PageResponse<>(tuple.getT1(), tuple.getT2(), query.getPageNum(), query.getPageSize()));
    }

    // ------------------------------------------------------------------ 组装细节

    private Mono<String> loadPageName(Long pageId) {
        return r2dbcEntityTemplate.select(SysMenuEntity.class)
                .matching(Query.query(Criteria.where("id").is(pageId).and("deleteStatus").is(false)))
                .one()
                .map(SysMenuEntity::getName)
                .defaultIfEmpty("");
    }

    /**
     * 该页全部规则行（含 {@code entity_group} 空白的遗留行，孤儿组也要能被看到与删掉）。
     */
    private Mono<List<PermissionColumnRuleEntity>> loadRuleRows(Long pageId) {
        return r2dbcEntityTemplate
                .select(PermissionColumnRuleEntity.class)
                .matching(Query.query(Criteria.where("menu_id").is(pageId).and("delete_status").is(false)))
                .all()
                .collectList();
    }

    /**
     * 规则行按组名分桶；{@code entity_group} 空白/畸形的行归到"未配组"桶（键为空串），
     * 与 {@code ColumnScopeResolver.buildPageCache} 的忽略口径一致（运行期不生效，配置台看得见才删得掉）。
     */
    private Map<String, List<PermissionColumnRuleEntity>> bucketByGroup(List<PermissionColumnRuleEntity> rows) {
        Map<String, List<PermissionColumnRuleEntity>> byGroup = new TreeMap<>();
        for (PermissionColumnRuleEntity row : rows) {
            String group;
            try {
                group = PermissionColumnRuleBasicInfo.requireGroup(row.getEntityGroup());
            } catch (PermissionColumnEntityGroupInvalidException ex) {
                group = "";
            }
            byGroup.computeIfAbsent(group, key -> new ArrayList<>()).add(row);
        }
        return byGroup;
    }

    /**
     * 单个实体组的配置卡组装（D16/D12 的读模型面）：规则 + 组内版本戳 + 该组本页接口面 + 字段面。
     *
     * @param pageId      页面菜单 id（元数据查询坐标，随调用链显式传入，不留第二份隐式口径）
     * @param entityGroup 组名（"未配组"历史行桶为空串）
     * @param derived     组名是否 ∈ 该页当前派生出的组集合（{@code EntityGroupResolver.entityGroups}，D3/V30 的同一份口径）
     * @param apis        该组本页接口面（D5）
     * @param rows        该 (页面,组) 的规则行
     */
    private Mono<RuleConsoleView.GroupConsole> groupConsole(Long pageId, String entityGroup, boolean derived,
                                                            Set<String> apis,
                                                            List<PermissionColumnRuleEntity> rows) {
        RuleConsoleView.GroupConsole console = new RuleConsoleView.GroupConsole();
        console.setEntityGroup(entityGroup);
        // orphan 的语义 = <b>运行期不生效</b>，与 {@code ColumnScopeResolver.buildPageCache} 的忽略条件逐字对齐：
        // 该类的 derivedGroups 取的是 {@code apiGroupIndex.values()}（C-1 里"无 api 的按钮不进 index"），
        // 故组名派生得出但一个接口都没登记（按钮有权限码未登记 api）同样被运行期忽略 → 这里也必须标 orphan，
        // 否则配置台显示"已生效"而实际不剔列（预览侧同一条口径见 PermissionColumnPreviewService.groupItem）。
        console.setOrphan(!derived || apis.isEmpty());
        console.setOwnEndpoints(new ArrayList<>(new TreeSet<>(apis)));
        console.setListApis(listApis(console.getOwnEndpoints()));
        console.setVersion(RuleVersionStamp.of(rows));
        console.setStructFields(sorted(FieldLockMetadata.STRUCT_FIELDS));
        console.setRules(rows.stream().map(this::toRuleItem).toList());
        // 组名不在派生集合（含"未配组"空串桶）= 保存会被 V30 拒绝的脏坐标：只回规则，字段面留空。
        // 注意这里用 derived 而不是上面的 orphan：组派生得出但无 api 时仍要给元数据/必填，
        // 否则管理员在"重新配置"前连该勾什么都看不见（置灰清单宁多勿少，同 FieldLockMetadata D11 口径）。
        if (!derived) {
            console.setLockedFields(console.getStructFields());
            console.setRequiredFields(List.of());
            console.setMetaCandidates(List.of());
            console.setCandidates(mergeCandidates(console.getMetaCandidates(), console.getStructFields(),
                    console.getRequiredFields()));
            return Mono.just(console);
        }
        return Mono.zip(fieldLockMetadata.requiredFields(pageId, entityGroup),
                        fieldLockMetadata.lockedFields(pageId, entityGroup),
                        fieldLockMetadata.fieldCandidates(pageId, entityGroup))
                .map(tuple -> {
                    console.setRequiredFields(sorted(tuple.getT1()));
                    console.setLockedFields(sorted(tuple.getT2()));
                    console.setMetaCandidates(tuple.getT3().stream()
                            .map(candidate -> toCandidateView(candidate.key(), candidate.label()))
                            .toList());
                    // candidates 必须在服务端拼好下发：C-5 不开新端点，{@link #fieldCandidates} 只是内部读模型方法，
                    // 配置台唯一的取数入口就是 ruleConsole —— 留 null 等于强迫前端再拼一份并集口径（违反 D12 单口径）。
                    console.setCandidates(mergeCandidates(console.getMetaCandidates(), console.getStructFields(),
                            console.getRequiredFields()));
                    return console;
                });
    }

    private RuleConsoleView.RuleItem toRuleItem(PermissionColumnRuleEntity row) {
        RuleConsoleView.RuleItem item = new RuleConsoleView.RuleItem();
        item.setId(row.getId());
        item.setRoleIds(readIds(row.getRoleIds()));
        item.setDeptIds(readIds(row.getDeptIds()));
        item.setPostIds(readIds(row.getPostIds()));
        item.setUserIds(readIds(row.getUserIds()));
        item.setFieldRules(readFieldRules(row.getFieldRules()));
        return item;
    }

    /**
     * 该组本页<b>可探测读接口</b>（D12 探测目标，按探测优先级排序的白名单；<b>前端取第 0 条探测一次即可</b>）：
     * <ol>
     *   <li>第一优先级：尾段 ∈ {@code index/list/page}（分页列表，{@code post(api, {pageNum, pageSize})} 必然可用）；</li>
     *   <li>第二优先级：尾段以 {@code query}/{@code get} 开头（读语义，可能要额外入参）；</li>
     *   <li>第三优先级：尾段 ∈ {@code recycle/tree/all}（读语义，响应未必分页）；</li>
     *   <li>三者都空 → 空数组（该组没有可探测的读接口，前端降级为元数据 + 手工补录）。</li>
     * </ol>
     * 前一档非空即<b>不</b>返回后一档（宁缺不滥：把 {@code /sys/dict/getItemLabel} 排在 {@code /sys/dict/index}
     * 前面就会让前端探测一个必填入参缺失的接口，正是 V17"解析字段报错"的原样复发）。
     * 写接口与"要特殊入参"的接口（{@code saveByMenu}、{@code ruleConsole}、{@code GET /sys/userPost?userId}）
     * 永不进入；档位内按路径升序，输出确定可复现。
     */
    private List<String> listApis(List<String> endpoints) {
        if (endpoints == null || endpoints.isEmpty()) {
            return List.of();
        }
        List<Predicate<String>> tiers = List.of(this::isPageListApi, this::isQueryLikeReadApi, this::isSecondaryReadApi);
        for (Predicate<String> tier : tiers) {
            List<String> picked = endpoints.stream().filter(tier).sorted().toList();
            if (!picked.isEmpty()) {
                return Collections.unmodifiableList(picked);
            }
        }
        return List.of();
    }

    private boolean isPageListApi(String api) {
        return PAGE_LIST_TAILS.contains(tailSegment(api));
    }

    private boolean isQueryLikeReadApi(String api) {
        String tail = tailSegment(api);
        return tail.startsWith(QUERY_TAIL_PREFIX) || tail.startsWith(GET_TAIL_PREFIX);
    }

    private boolean isSecondaryReadApi(String api) {
        return SECONDARY_READ_TAILS.contains(tailSegment(api));
    }

    /**
     * 最后一个非空路径段并转小写（{@code /gen/column/bind/create → create}、{@code /sys/userPost → userpost}）；
     * 只做整段相等或前缀比较，不用 contains，故 {@code /gen/columns/queryByInfoId} 与
     * {@code /gen/column/bind/create} 不会互相误伤。
     */
    private static String tailSegment(String api) {
        if (api == null) {
            return "";
        }
        String path = api.trim();
        while (path.endsWith("/")) {
            path = path.substring(0, path.length() - 1);
        }
        int slash = path.lastIndexOf('/');
        return (slash < 0 ? path : path.substring(slash + 1)).toLowerCase();
    }

    private List<RuleConsoleView.FieldCandidateView> mergeCandidates(List<RuleConsoleView.FieldCandidateView> meta,
                                                                     List<String> structFields,
                                                                     List<String> requiredFields) {
        Map<String, RuleConsoleView.FieldCandidateView> merged = new LinkedHashMap<>();
        if (meta != null) {
            meta.forEach(candidate -> merged.putIfAbsent(candidate.getKey(), candidate));
        }
        for (String key : new LinkedHashSet<>(concat(structFields, requiredFields))) {
            merged.putIfAbsent(key, toCandidateView(key, key));
        }
        return List.copyOf(merged.values());
    }

    private static List<String> concat(List<String> a, List<String> b) {
        List<String> all = new ArrayList<>();
        if (a != null) {
            all.addAll(a);
        }
        if (b != null) {
            all.addAll(b);
        }
        return all;
    }

    private static RuleConsoleView.FieldCandidateView toCandidateView(String key, String label) {
        RuleConsoleView.FieldCandidateView view = new RuleConsoleView.FieldCandidateView();
        view.setKey(key);
        view.setLabel(label);
        return view;
    }

    private List<String> sorted(Set<String> keys) {
        if (keys == null || keys.isEmpty()) {
            return List.of();
        }
        return keys.stream().sorted().toList();
    }

    private String normalizedGroup(String entityGroup) {
        try {
            return PermissionColumnRuleBasicInfo.requireGroup(entityGroup);
        } catch (PermissionColumnEntityGroupInvalidException ex) {
            return "";
        }
    }

    private List<Long> readIds(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return objectMapper.readValue(json, LONG_LIST);
        } catch (Exception ex) {
            throw new RuntimeException("Failed to read permission column rule subjects", ex);
        }
    }

    private List<PermissionColumnRuleBasicInfo.FieldRule> readFieldRules(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return objectMapper.readValue(json, FIELD_RULE_LIST);
        } catch (Exception ex) {
            throw new RuntimeException("Failed to read permission column field rules", ex);
        }
    }
}
