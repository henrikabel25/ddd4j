package com.ddd4j.application.service.permissionColumn;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ddd4j.domain.auth.ReactiveSecurityUtils;
import com.ddd4j.domain.permissionColumn.PermissionColumnRuleBasicInfo;
import com.ddd4j.domain.user.exception.UserNotFoundException;
import com.ddd4j.infrastructure.cache.util.ReactiveRedisCacheHelper;
import com.ddd4j.infrastructure.persistence.entity.PermissionColumnRuleEntity;
import com.ddd4j.infrastructure.persistence.entity.SysMenuEntity;
import com.ddd4j.infrastructure.persistence.entity.SysRoleEntity;
import com.ddd4j.infrastructure.persistence.entity.SysUserEntity;
import com.ddd4j.infrastructure.persistence.entity.SysUserPostEntity;
import com.ddd4j.infrastructure.persistence.entity.SysUserRoleEntity;
import com.ddd4j.infrastructure.persistence.r2dbc.PermissionColumnRuleRepository;
import com.ddd4j.infrastructure.persistence.r2dbc.SysRoleRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.r2dbc.core.R2dbcEntityTemplate;
import org.springframework.data.relational.core.query.Criteria;
import org.springframework.data.relational.core.query.Query;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.time.Duration;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 列级范围解析（Permission 上下文 OHS）：给定 (用户, 页面menuId, api路径) 解析有效可见字段。
 * 规则：ADMIN 角色豁免 = ALL（V14）；api 匹配不到按钮 = ALL（fail-open，V16）；
 * 按钮无规则或用户不命中任何规则 = ALL（D5，V1/V8）；命中规则 field_rules 取并集（V7），
 * 并集为空 = 无任何可见字段（V9，与"无规则=全部可见"严格区分）；
 * create 按钮无规则时兄弟兜底共用同页面 update 按钮的规则（V6）；
 * update/create 均无规则时继续兜底同页面 index 按钮的规则（BUG-C4：前端表单按 Index scope 隐藏字段，
 * 写路径必须同口径拦截，否则受限用户编辑保存会把被隐藏字段清成 NULL；兜底链 create→update→index、update→index）。
 * 主体匹配口径（D13）：角色 = 用户全部角色交集；部门 = 用户直属 dept_id 精确相等（不递归子部门）；
 * 岗位 = 任职岗位交集（不展开子岗位）；用户 = id 相等；规则行内四列"或"关系。
 * 结果缓存 key：col:scope:{userId}:{pageMenuId}（页面级 ColumnScopePageCache，规则保存/级联时已统一失效 col:scope:*）。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ColumnScopeResolver {

    public static final String CACHE_KEY_PREFIX = "col:scope:";

    private static final String ADMIN_ROLE_CODE = "ADMIN";

    private static final String CREATE_PERMISSION_SUFFIX = ":create";

    private static final String UPDATE_PERMISSION_SUFFIX = ":update";

    private static final String INDEX_PERMISSION_SUFFIX = ":index";

    private static final Duration CACHE_TTL = Duration.ofMinutes(30);

    private static final TypeReference<List<Long>> LONG_LIST = new TypeReference<>() {
    };

    private static final TypeReference<List<PermissionColumnRuleBasicInfo.FieldRule>> FIELD_RULE_LIST = new TypeReference<>() {
    };

    private final R2dbcEntityTemplate r2dbcEntityTemplate;

    private final SysRoleRepository sysRoleRepository;

    private final PermissionColumnRuleRepository permissionColumnRuleRepository;

    private final ReactiveRedisCacheHelper reactiveRedisCacheHelper;

    private final ObjectMapper objectMapper;

    /**
     * 授权主体快照：用户 id/用户名 + 全部角色（id 与 code）+ 直属部门 id + 任职岗位 id + 是否 ADMIN。
     */
    public record UserSubjects(Long userId, String username, List<Long> roleIds, List<String> roleCodes,
                               Long deptId, List<Long> postIds, boolean admin) {
    }

    /**
     * 解析后的规则行：四个主体列与 field_rules 均已从 JSON 列解析为集合。
     */
    public record ParsedRule(Long id, Long menuId, List<Long> roleIds, List<Long> deptIds,
                             List<Long> postIds, List<Long> userIds,
                             List<PermissionColumnRuleBasicInfo.FieldRule> fieldRules) {
    }

    /**
     * 解析当前登录用户在指定页面/接口下的可见字段（带缓存）。
     * 运行时读路径入口：任何解析异常一律 fail-open 返回 ALL（D5）。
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
     */
    public Mono<ColumnScopeResult> resolve(UserSubjects subjects, Long pageMenuId, String apiPath) {
        if (subjects == null || subjects.admin() || pageMenuId == null) {
            return Mono.just(ColumnScopeResult.all());
        }
        String key = CACHE_KEY_PREFIX + subjects.userId() + ":" + pageMenuId;
        String api = normalizeApi(apiPath);
        return reactiveRedisCacheHelper.getOrLoad(key, ColumnScopePageCache.class, CACHE_TTL,
                        () -> loadPageScopes(subjects, pageMenuId))
                .map(cache -> {
                    if (api == null || cache.getByApi() == null) {
                        return ColumnScopeResult.all();
                    }
                    ColumnScopeResult result = cache.getByApi().get(api);
                    return result != null ? result : ColumnScopeResult.all();
                })
                .defaultIfEmpty(ColumnScopeResult.all());
    }

    /**
     * 加载授权主体快照：用户（直属部门）+ 全部有效角色 + 任职岗位；ADMIN 角色标记豁免。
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
        return Mono.zip(userMono, rolesMono, postIdsMono)
                .map(tuple -> {
                    List<String> roleCodes = tuple.getT2().stream().map(SysRoleEntity::getRoleCode).toList();
                    List<Long> roleIds = tuple.getT2().stream().map(SysRoleEntity::getId).toList();
                    return new UserSubjects(userId, tuple.getT1().getUsername(), roleIds, roleCodes,
                            tuple.getT1().getDeptId(), tuple.getT3(), roleCodes.contains(ADMIN_ROLE_CODE));
                });
    }

    /**
     * 主体匹配：规则行内四列"或"关系，任一维度命中即匹配。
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
        if (!Collections.disjoint(rule.postIds(), subjects.postIds())) {
            return true;
        }
        return rule.userIds().contains(subjects.userId());
    }

    /**
     * 合并命中规则：无命中 = ALL（fail-open）；否则 field_rules 的 key 取并集（并集可能为空 = 无任何可见字段）。
     * 供运行时解析与生效预览复用。
     */
    public ColumnScopeResult merge(List<ParsedRule> hits) {
        if (hits == null || hits.isEmpty()) {
            return ColumnScopeResult.all();
        }
        Set<String> fields = new LinkedHashSet<>();
        Map<String, String> labels = new LinkedHashMap<>();
        for (ParsedRule hit : hits) {
            for (PermissionColumnRuleBasicInfo.FieldRule fieldRule : hit.fieldRules()) {
                fields.add(fieldRule.key());
                labels.putIfAbsent(fieldRule.key(), fieldRule.label());
            }
        }
        return ColumnScopeResult.of(fields, labels);
    }

    /**
     * 解析规则行 JSON 列（NULL/空白 = 空集合）。
     */
    public ParsedRule parseRule(PermissionColumnRuleEntity entity) {
        return new ParsedRule(entity.getId(), entity.getMenuId(), parseIds(entity.getRoleIds()),
                parseIds(entity.getDeptIds()), parseIds(entity.getPostIds()), parseIds(entity.getUserIds()),
                parseFieldRules(entity.getFieldRules()));
    }

    /**
     * api 路径规范化：剥离可能的 HTTP 方法前缀（如 "GET /sys/user/index" → "/sys/user/index"）。
     * sys_menu.api 实际数据为纯路径（无方法前缀），此处仅做容错。
     */
    public String normalizeApi(String apiPath) {
        if (apiPath == null) {
            return null;
        }
        String path = apiPath.trim();
        if (path.isEmpty()) {
            return null;
        }
        int space = path.indexOf(' ');
        if (space > 0 && path.substring(0, space).matches("(?i)GET|POST|PUT|DELETE|PATCH")) {
            path = path.substring(space + 1).trim();
        }
        return path;
    }

    /**
     * 页面级解析：加载页面全部按钮与这些按钮的规则，逐按钮计算结果（含 create/update 兄弟兜底），
     * 以按钮 api 为键输出页面缓存。
     */
    private Mono<ColumnScopePageCache> loadPageScopes(UserSubjects subjects, Long pageMenuId) {
        return r2dbcEntityTemplate.select(SysMenuEntity.class)
                .matching(Query.query(Criteria.where("parentId").is(pageMenuId)
                        .and("menuType").is(3).and("deleteStatus").is(false)))
                .all()
                .collectList()
                .flatMap(buttons -> {
                    if (buttons.isEmpty()) {
                        return Mono.just(new ColumnScopePageCache(Map.of()));
                    }
                    List<Long> buttonIds = buttons.stream().map(SysMenuEntity::getId).toList();
                    return permissionColumnRuleRepository.findByMenuIdInAndDeleteStatus(buttonIds, false)
                            .collectList()
                            .map(entities -> buildPageCache(subjects, buttons, entities));
                });
    }

    private ColumnScopePageCache buildPageCache(UserSubjects subjects, List<SysMenuEntity> buttons,
                                                List<PermissionColumnRuleEntity> entities) {
        Map<Long, List<ParsedRule>> rulesByMenu = entities.stream()
                .map(this::parseRule)
                .collect(Collectors.groupingBy(ParsedRule::menuId));
        // create 兄弟兜底的目标：同页面权限码形如 *:update 的按钮（D3/V6）
        SysMenuEntity updateButton = buttons.stream()
                .filter(b -> b.getPermission() != null && b.getPermission().endsWith(UPDATE_PERMISSION_SUFFIX))
                .findFirst()
                .orElse(null);
        List<ParsedRule> updateRules = updateButton == null
                ? List.of()
                : rulesByMenu.getOrDefault(updateButton.getId(), List.of());
        // update/create 均无规则时的兜底目标：同页面权限码形如 *:index 的按钮（BUG-C4）
        SysMenuEntity indexButton = buttons.stream()
                .filter(b -> b.getPermission() != null && b.getPermission().endsWith(INDEX_PERMISSION_SUFFIX))
                .findFirst()
                .orElse(null);
        List<ParsedRule> indexRules = indexButton == null
                ? List.of()
                : rulesByMenu.getOrDefault(indexButton.getId(), List.of());
        Map<String, ColumnScopeResult> byApi = new LinkedHashMap<>();
        for (SysMenuEntity button : buttons) {
            String api = normalizeApi(button.getApi());
            if (api == null) {
                continue;
            }
            String permission = button.getPermission();
            List<ParsedRule> effectiveRules = rulesByMenu.getOrDefault(button.getId(), List.of());
            // create 无规则时先兄弟兜底同页面 update（V6）
            if (effectiveRules.isEmpty() && permission != null && permission.endsWith(CREATE_PERMISSION_SUFFIX)) {
                effectiveRules = updateRules;
            }
            // update/create 均无规则时继续兜底同页面 index（BUG-C4：前端按 Index scope 隐藏字段，写路径同口径）
            if (effectiveRules.isEmpty() && permission != null
                    && (permission.endsWith(CREATE_PERMISSION_SUFFIX) || permission.endsWith(UPDATE_PERMISSION_SUFFIX))) {
                effectiveRules = indexRules;
            }
            List<ParsedRule> hits = effectiveRules.stream()
                    .filter(rule -> matches(rule, subjects))
                    .toList();
            byApi.put(api, merge(hits));
        }
        return new ColumnScopePageCache(byApi);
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

    private List<PermissionColumnRuleBasicInfo.FieldRule> parseFieldRules(String json) {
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
     * 收集页面全部规则（按按钮分组），供生效预览按父页面组装卡片。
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
     * 按 id 逐条加载按钮菜单（供生效预览翻译按钮名称/api/权限码）。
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
}
