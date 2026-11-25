package com.ddd4j.application.service.permissionColumn;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ddd4j.application.service.permissionColumn.dto.DataClassSummaryView;
import com.ddd4j.application.service.permissionColumn.dto.PermissionColumnRulePageQuery;
import com.ddd4j.application.service.permissionColumn.dto.PermissionColumnRuleView;
import com.ddd4j.application.service.permissionColumn.dto.PermissionColumnRuleViewMapStruct;
import com.ddd4j.application.service.permissionColumn.dto.RuleConsoleView;
import com.ddd4j.application.service.role.OwnerRoleChecker;
import com.ddd4j.domain.auth.ReactiveSecurityUtils;
import com.ddd4j.domain.permissionColumn.ColumnRuleAction;
import com.ddd4j.domain.permissionColumn.ColumnRuleCoordinate;
import com.ddd4j.domain.util.PageResponse;
import com.ddd4j.infrastructure.persistence.entity.PermissionColumnRuleEntity;
import com.ddd4j.infrastructure.persistence.r2dbc.PermissionColumnRuleRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.r2dbc.core.R2dbcEntityTemplate;
import org.springframework.data.relational.core.query.Criteria;
import org.springframework.data.relational.core.query.Query;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Mono;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * 列权限规则读模型（子域 1 配置台 + 通用 CRUD 列表）。读路径直查库，不穿领域对象。
 *
 * <h2>坐标 = 数据类 × 动作 × 主体组（C-1）</h2>
 * {@code ruleConsole(targetClass)} 一次返回<b>该数据类</b>的渲染面：字段面（扫描产物：字段清单、
 * 必填、结构、置灰集）+ 三个动作各一份卡片（{@code READ}/{@code CREATE}/{@code UPDATE}，互相独立），
 * 每张卡片里按<b>主体组</b>列规则，每条规则带自己那一组的版本戳（D15：乐观锁粒度是 (数据类, 动作, 主体组)）。
 *
 * <h2>字段面只有一个来源</h2>
 * 清单、必填、结构全部来自 {@link ScanBaseline}（F2 扫描产物），与保存校验读的是同一份——
 * 配置台显示的、保存时拒绝的、运行期屏蔽的必须是同一批字段名，否则"置灰"与"拒绝"会各说各话。
 * 页面/实体组那套派生（{@code EntityGroupResolver} 一类）不再参与本读模型，旧的字段元数据常量表已随之删除。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PermissionColumnRuleQueryService {

    private static final TypeReference<List<Long>> LONG_LIST = new TypeReference<>() {
    };

    private static final TypeReference<List<String>> STRING_LIST = new TypeReference<>() {
    };

    private final R2dbcEntityTemplate r2dbcEntityTemplate;

    private final PermissionColumnRuleViewMapStruct mapStruct;

    private final ObjectMapper objectMapper;

    private final PermissionColumnRuleRepository permissionColumnRuleRepository;

    private final ScanBaseline scanBaseline;

    private final RuleSubjectFingerprint fingerprint;

    private final OwnerRoleChecker ownerRoleChecker;

    /**
     * 配置台取数（C-5 唯一的取数入口，端点 {@code POST /ruleConsole?targetClass=}）。
     * <p>类名形式非法 → 1972；类不在扫描清单里<b>不报错</b>：{@code known=false} + 空字段面 +
     * 既有规则照常返回（否则改名后的历史规则在配置台里既看不见也删不掉）。
     * <p>{@code owner} 由服务端判（D7 双重校验，F8 禁止前端自判）；取不到当前用户按非 owner 处理。
     */
    public Mono<RuleConsoleView> ruleConsole(String targetClass) {
        String className = ColumnRuleCoordinate.requireClassName(targetClass);
        return ownerFlag()
                .flatMap(owner -> loadRuleRows(className).map(rows -> assemble(className, rows, owner)));
    }

    /**
     * 当前用户是否 owner。取不到认证主体时按 {@code false}（读模型只为界面显示提示，不该因坐标可正常
     * 打开而报错）——与 {@code MenuScopeValidator.isAuthorizedForCurrentUser} 同一写法。
     */
    private Mono<Boolean> ownerFlag() {
        return ReactiveSecurityUtils.getCurrentUserId()
                .onErrorResume(AccessDeniedException.class, e -> Mono.empty())
                .flatMap(ownerRoleChecker::hasOwnerRole)
                .defaultIfEmpty(false);
    }

    /**
     * 数据清单（左侧面板用）：返回所有扫描到的数据类基本信息。
     * <p>来源：{@link ScanBaseline} 的内存快照，按类名排序输出。
     */
    public Mono<List<DataClassSummaryView>> listDataClasses() {
        return Mono.fromCallable(() -> {
            List<DataClassSummaryView> result = new ArrayList<>();
            for (ScannedClass scanned : scanBaseline.current().sortedClasses()) {
                DataClassSummaryView view = new DataClassSummaryView();
                view.setTargetClass(scanned.className());
                view.setSimpleName(scanned.simpleName());
                view.setPagePaths(new ArrayList<>(scanned.pagePaths()));
                view.setKnown(true);
                result.add(view);
            }
            return result;
        });
    }

    public Mono<PageResponse<PermissionColumnRuleView>> index(PermissionColumnRulePageQuery query) {
        return page(query, false);
    }

    public Mono<PageResponse<PermissionColumnRuleView>> recycle(PermissionColumnRulePageQuery query) {
        return page(query, true);
    }

    // ------------------------------------------------------------------ 配置台组装

    private RuleConsoleView assemble(String className, List<PermissionColumnRuleEntity> rows, boolean owner) {
        RuleConsoleView view = new RuleConsoleView();
        view.setTargetClass(className);
        view.setSimpleName(simpleName(className));
        view.setOwner(owner);

        Optional<ScannedClass> scanned = scanBaseline.scanned(className);
        view.setKnown(scanned.isPresent());
        view.setPagePaths(sorted(scanned.map(ScannedClass::pagePaths).orElse(Set.of())));
        List<String> structFields = sorted(scanned.map(ScannedClass::structFields).orElse(Set.of()));
        List<String> requiredFields = sorted(scanned.map(ScannedClass::requiredFields).orElse(Set.of()));
        view.setStructFields(structFields);
        view.setRequiredFields(requiredFields);
        Set<String> locked = new LinkedHashSet<>(structFields);
        locked.addAll(requiredFields);
        view.setLockedFields(new ArrayList<>(locked));

        // 候选 = 扫描到的字段（源码声明顺序）∪ 规则里已屏蔽但已扫不到的字段。
        // 后者必须出现：类改名/字段删掉以后，管理员连"把叉去掉"都做不了就成了死规则（宁多勿少）。
        Set<String> candidateKeys = new LinkedHashSet<>(scanned.map(ScannedClass::fieldNames).orElse(List.of()));
        rows.forEach(row -> candidateKeys.addAll(readExcluded(row.getExcludedFields())));
        List<RuleConsoleView.FieldCandidateView> candidates = new ArrayList<>();
        candidateKeys.forEach(key -> candidates.add(toCandidateView(key, key)));
        view.setCandidates(candidates);

        List<RuleConsoleView.ActionConsole> actions = new ArrayList<>();
        for (ColumnRuleAction action : ColumnRuleAction.values()) {
            actions.add(actionConsole(action, rows));
        }
        view.setActions(actions);
        return view;
    }

    /**
     * 一个动作一份卡片：该 (数据类, 动作) 下按主体组分组的规则，每条规则带本组版本戳。
     * 没配过规则的动作出一张空卡片（前端据此渲染"全部可见"，与"没有这个动作"区分）。
     */
    private RuleConsoleView.ActionConsole actionConsole(ColumnRuleAction action, List<PermissionColumnRuleEntity> rows) {
        RuleConsoleView.ActionConsole console = new RuleConsoleView.ActionConsole();
        console.setAction(action.name());

        Map<String, List<PermissionColumnRuleEntity>> rowsBySubject = new LinkedHashMap<>();
        rows.stream()
                .filter(row -> action.name().equals(trimmed(row.getAction())))
                .sorted(Comparator.comparing(row -> row.getId() == null ? 0L : row.getId()))
                .forEach(row -> rowsBySubject
                        .computeIfAbsent(fingerprint.of(row), key -> new ArrayList<>())
                        .add(row));

        List<RuleConsoleView.RuleItem> items = new ArrayList<>();
        rowsBySubject.forEach((subjectKey, groupRows) -> {
            String version = RuleVersionStamp.of(groupRows);
            groupRows.forEach(row -> items.add(toRuleItem(row, subjectKey, version)));
        });
        items.sort(Comparator.comparing(RuleConsoleView.RuleItem::getSubjectKey));
        console.setRules(items);
        return console;
    }

    private RuleConsoleView.RuleItem toRuleItem(PermissionColumnRuleEntity row, String subjectKey, String version) {
        RuleConsoleView.RuleItem item = new RuleConsoleView.RuleItem();
        item.setId(row.getId());
        item.setSubjectKey(subjectKey);
        item.setVersion(version);
        item.setRoleIds(readIds(row.getRoleIds()));
        item.setDeptIds(readIds(row.getDeptIds()));
        item.setDeptTreeIds(readIds(row.getDeptTreeIds()));
        item.setPostIds(readIds(row.getPostIds()));
        item.setUserIds(readIds(row.getUserIds()));
        item.setExcludedFields(readExcluded(row.getExcludedFields()));
        return item;
    }

    private static String simpleName(String className) {
        int last = className.lastIndexOf('.');
        return last < 0 ? className : className.substring(last + 1);
    }

    /**
     * 该数据类的全部存活规则行。没有坐标的老行（{@code target_class} 空串）不在其中：
     * 它不属于任何数据类，由失效规则那一轮单独列出与清理。
     */
    private Mono<List<PermissionColumnRuleEntity>> loadRuleRows(String targetClass) {
        return permissionColumnRuleRepository.findByTargetClassAndDeleteStatus(targetClass, false).collectList();
    }

    // ------------------------------------------------------------------ 通用 CRUD 列表

    private Mono<PageResponse<PermissionColumnRuleView>> page(PermissionColumnRulePageQuery query, boolean recycled) {
        Criteria criteria = Criteria.where("delete_status").is(recycled);
        if (query.getRoleIds() != null && !query.getRoleIds().isEmpty()) {
            criteria = criteria.and(Criteria.where("role_ids").is(query.getRoleIds()));
        }
        if (query.getMenuId() != null) {
            criteria = criteria.and(Criteria.where("menu_id").is(query.getMenuId()));
        }
        if (isNotBlank(query.getTargetClass())) {
            criteria = criteria.and(Criteria.where("target_class").is(query.getTargetClass().trim()));
        }
        if (isNotBlank(query.getAction())) {
            criteria = criteria.and(Criteria.where("action").is(query.getAction().trim()));
        }
        if (query.getDeptIds() != null && !query.getDeptIds().isEmpty()) {
            criteria = criteria.and(Criteria.where("dept_ids").is(query.getDeptIds()));
        }
        if (query.getDeptTreeIds() != null && !query.getDeptTreeIds().isEmpty()) {
            criteria = criteria.and(Criteria.where("dept_tree_ids").is(query.getDeptTreeIds()));
        }
        if (query.getPostIds() != null && !query.getPostIds().isEmpty()) {
            criteria = criteria.and(Criteria.where("post_ids").is(query.getPostIds()));
        }
        if (query.getUserIds() != null && !query.getUserIds().isEmpty()) {
            criteria = criteria.and(Criteria.where("user_ids").is(query.getUserIds()));
        }
        Query qry = Query.query(criteria)
                .limit(query.getPageSize())
                .offset((long) (query.getPageNum() - 1) * query.getPageSize());
        Mono<List<PermissionColumnRuleView>> list = r2dbcEntityTemplate.select(PermissionColumnRuleEntity.class)
                .matching(qry).all().collectList().map(mapStruct::toViews);
        Mono<Long> count = r2dbcEntityTemplate.count(Query.query(criteria), PermissionColumnRuleEntity.class);
        return Mono.zip(list, count).map(tuple -> new PageResponse<>(tuple.getT1(), tuple.getT2(), query.getPageNum(),
                query.getPageSize()));
    }

    // ------------------------------------------------------------------ 组装细节

    private static boolean isNotBlank(String raw) {
        return raw != null && !raw.isBlank();
    }

    private static String trimmed(String raw) {
        return raw == null ? "" : raw.trim();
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

    private List<Long> readIds(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return objectMapper.readValue(json, LONG_LIST);
        } catch (JsonProcessingException ex) {
            log.warn("列权限规则主体列不是合法 JSON 数组，列表按空处理：{}", json, ex);
            return List.of();
        }
    }

    private List<String> readExcluded(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return objectMapper.readValue(json, STRING_LIST);
        } catch (JsonProcessingException ex) {
            log.warn("列权限规则屏蔽清单不是合法 JSON 数组，列表按空处理：{}", json, ex);
            return List.of();
        }
    }
}
