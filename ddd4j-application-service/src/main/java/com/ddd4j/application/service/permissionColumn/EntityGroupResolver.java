package com.ddd4j.application.service.permissionColumn;

import com.ddd4j.infrastructure.persistence.entity.SysMenuEntity;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.r2dbc.core.R2dbcEntityTemplate;
import org.springframework.data.relational.core.query.Criteria;
import org.springframework.data.relational.core.query.Query;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.Collections;
import java.util.Comparator;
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
 * 实体组派生与接口归属反查（Permission/System 上下文 OHS，子域 4 + 5，D18/D5/D7/D3）。
 * <p>职责：把 {@code sys_menu} 的按钮数据换算成"页面 × 实体组"坐标系（D1 的新授权坐标），
 * 供列范围解析（批 3 Agent 5）、规则保存校验与配置台读模型（批 4 Agent 6）消费。
 * <b>纯派生、只读</b>：不写库、不写缓存、不引入组名字典表（D3 明确"本需求不引入组名字典表"）。
 *
 * <h3>口径依据</h3>
 * <ul>
 *   <li><b>D18 组名派生</b>：实体组 = 按钮权限码的前两段（{@code sys:user:list → sys:user}、
 *       {@code gen:table:edit → gen:table}），即 SQL 侧 {@code substring_index(permission,':',2)}。
 *       E12 实测 13 页 109 按钮按此口径<b>无歧义</b>，故组名由现成数据派生、管理员无需手工录入。</li>
 *   <li><b>D5 本页接口面</b>：只有"本页该实体组登记的接口"参与剔列，别的页面登记的接口被本页调用时
 *       自动豁免（下拉/树/选择器与权限控制台自举安全，E7）。判定面就是 {@link #apiGroupIndex(Long)}：
 *       <b>不在 map 里的 api 一律不属于本页</b> → 调用方据此豁免。</li>
 *   <li><b>D7 接口反查兜底</b>：X-Menu-Id 缺失/非法时用 api 反查其真实所属 (页面, 组) 再解析，
 *       可行性来自 <b>E3 单值</b>（实测同一 api 既不跨页面、也不跨按钮，108 个有 api 的按钮 108 个唯一归属）。
 *       因此本类把"查出 0 个页面"与"查出 &gt;1 个页面"同样视为<b>反查不到</b>，返回 {@code Mono.empty()}，
 *       由调用方 fail-open（D9），绝不猜一个。</li>
 *   <li><b>D3/D9 孤儿组</b>：权限码被管理员改动会让既有规则的组名漂出该页派生集合。
 *       {@link #isOrphanGroup(String, Set)} 只做判定（不在派生集合里 = 孤儿），
 *       <b>运行期一律 fail-open</b>（D9 同口径），配置台据此标注"该组已无接口，请重新配置"；
 *       规则行的 {@code entity_group} 为 NULL/空白（DDL D2 的 {@code DEFAULT ''} 历史行）同样判为孤儿。</li>
 *   <li><b>D8 无兜底链</b>：本类不做 {@code :index/:update/:create} 后缀识别、不做兄弟兜底，
 *       组与接口只由权限码前两段与 api 登记决定。</li>
 * </ul>
 *
 * <h3>按钮集合的取法</h3>
 * 与现行 {@code ColumnScopeResolver} 完全一致：{@code parentId = pageId and menuType = 3 and deleteStatus = false}。
 * 依据实测：109 个按钮<b>全部</b>直接挂在 menu_type=2 页面下（"父节点不是存活页面"的按钮计数为 0），无中间层。
 * 无权限码或权限码段数不足 2 的按钮<b>不参与列权限</b>（fail-open，D3/D9），故其 api 不进入组坐标与索引；
 * 实测该类按钮数为 0，此处仍按通用口径防御。
 *
 * <h3>normalizeApi 的重复实现说明</h3>
 * {@link #normalizeApi(String)} 与 {@code ColumnScopeResolver.normalizeApi} 语义逐字符一致（剥 HTTP 方法前缀、
 * 空白转 null）。批 2 与批 3 必须零文件交集，故此处自带一份；收敛为单一入口由批 3 Agent 5 在重写
 * {@code ColumnScopeResolver} 时完成（届时删除列侧重复实现，统一调用本方法）。
 *
 * <h3>异常口径</h3>
 * 本类不吞数据库异常（读失败原样向上抛）：fail-open 是调用方的统一口径
 * （{@code ColumnScopeResolver.resolve} 已 {@code onErrorResume} 兜 ALL），在此重复兜底会掩盖真实故障。
 * 参数非法（pageId/api 为 null 或空白）按"派生不出坐标"处理，返回空集合/空 Map/{@code Mono.empty()}，不抛异常。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class EntityGroupResolver {

    /**
     * 菜单节点类型：页面（列权限规则的挂载节点，D1/D3）。
     */
    private static final int MENU_TYPE_PAGE = 2;

    /**
     * 菜单节点类型：按钮（api 与权限码的登记节点，E4 已把 api 全部收敛到按钮）。
     */
    private static final int MENU_TYPE_BUTTON = 3;

    /**
     * 组名分隔符：权限码前两段即组名（D18），段数不足 2 派生不出组。
     */
    private static final char PERMISSION_SEPARATOR = ':';

    private final R2dbcEntityTemplate r2dbcEntityTemplate;

    /**
     * 一个页面的组坐标：组名 + 该组归属的按钮 api 集合（已 {@link #normalizeApi(String)}）。
     * apis 为该组在本页的接口面（D5"本页该组接口"的组成部分），配置台 ownEndpoints 与字段候选（D12）都由它派生。
     */
    public record PageGroup(String entityGroup, Set<String> apis) {
    }

    /**
     * api 的真实归属：所属页面 id + 所属实体组（D7 列侧兜底的结果）。
     */
    public record ApiOwner(Long pageId, String entityGroup) {
    }

    /**
     * 权限码前两段即组名：{@code sys:user:list → "sys:user"}；{@code gen:table:edit → "gen:table"}（D18）。
     * <p>无权限码 / 段数不足 2 → 返回 {@code null}，调用方按"该按钮不参与列权限"处理（fail-open，D3/D9）。
     * <p>额外做一次 trim（整体与两段接缝处的首尾空白）作容错：实测 109 个按钮权限码无空白，
     * 故与 SQL 侧 {@code substring_index(permission,':',2)} 输出完全相同；段内空白不处理（真实数据不存在）。
     *
     * @param permission sys_menu.permission 原始值，允许 null/空白
     * @return 组名（形如 {@code sys:user}），派生不出则为 null
     */
    public static String groupOfPermission(String permission) {
        if (permission == null) {
            return null;
        }
        String code = permission.trim();
        if (code.isEmpty()) {
            return null;
        }
        int first = code.indexOf(PERMISSION_SEPARATOR);
        if (first <= 0) {
            return null;
        }
        int second = code.indexOf(PERMISSION_SEPARATOR, first + 1);
        if (second < 0) {
            return null;
        }
        String group = code.substring(0, second).trim();
        return group.isEmpty() ? null : group;
    }

    /**
     * api 路径规范化：剥离可能的 HTTP 方法前缀（如 {@code "GET /sys/user/index" → "/sys/user/index"}）。
     * sys_menu.api 实际数据为纯路径（实测含空格的按钮 api 计数为 0），此处仅做容错。
     * <p>null / 全空白 → {@code null}（调用方按"该按钮无接口，不参与列权限"处理）。
     * <p>语义与 {@code ColumnScopeResolver.normalizeApi} 逐字符一致，批 3 收敛为单一入口后由本方法留任。
     *
     * @param apiPath 原始 api（可能带 HTTP 方法前缀），允许 null
     * @return 规范化后的路径，规范化不出则为 null
     */
    public static String normalizeApi(String apiPath) {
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
     * pageId → 该页全部组（按组名排序，D18 的坐标系全集）。
     * <p>空集合 = 该页无可参与列权限的按钮（按钮全无权限码，或该页没有按钮）。
     * <p>D3 保存校验用它做合法组集合：规则的 {@code entity_group} ∉ 本结果 → 拒绝并列出该页合法组集合（V30）。
     * 调用方需自行保证 pageId 是存活的 menu_type=2 页面（{@code MenuScopeValidator.isPageNode}）；
     * 本方法只按"父节点 = pageId 的按钮"派生，非页面 id 自然派生不出组（返回空集合）。
     *
     * @param pageId 页面菜单 id（menu_type=2）
     * @return 该页实体组列表，按组名升序
     */
    public Mono<List<PageGroup>> entityGroups(Long pageId) {
        return loadButtons(pageId)
                .collectList()
                .map(buttons -> {
                    Map<String, Set<String>> apisByGroup = new TreeMap<>();
                    for (SysMenuEntity button : buttons) {
                        String group = groupOfPermission(button.getPermission());
                        if (group == null) {
                            continue;
                        }
                        Set<String> apis = apisByGroup.computeIfAbsent(group, key -> new TreeSet<>());
                        String api = normalizeApi(button.getApi());
                        if (api != null) {
                            apis.add(api);
                        }
                    }
                    return apisByGroup.entrySet().stream()
                            .map(entry -> new PageGroup(entry.getKey(), Collections.unmodifiableSet(entry.getValue())))
                            .toList();
                });
    }

    /**
     * pageId → (归一化 api → 组名)。这是 D5"本页该组接口"的判定面：<b>不在 map 里的 api 一律不属于本页</b>
     * （跨页共享接口由此自动豁免，下拉/树/选择器与权限控制台自举安全，E7/V12/V13）。
     * <p>无权限码或无 api 的按钮不进入 map（该按钮不参与列权限，fail-open，D3/D9）。
     * <p>同一 api 在同页命中多个组属数据异常（E3 实测 0 例），此处按按钮 id 升序取第一个并 warn 记录，
     * 保证输出确定性，不做静默猜测。
     *
     * @param pageId 页面菜单 id（menu_type=2）
     * @return 归一化 api → 组名，按按钮 id 升序输出
     */
    public Mono<Map<String, String>> apiGroupIndex(Long pageId) {
        return loadButtons(pageId)
                .collectList()
                .map(buttons -> {
                    Map<String, String> index = new LinkedHashMap<>();
                    for (SysMenuEntity button : sortedById(buttons)) {
                        String group = groupOfPermission(button.getPermission());
                        if (group == null) {
                            continue;
                        }
                        String api = normalizeApi(button.getApi());
                        if (api == null) {
                            continue;
                        }
                        String existing = index.putIfAbsent(api, group);
                        if (existing != null && !existing.equals(group)) {
                            log.warn("api {} 在本页同时归属实体组 {} 与 {}（E3 实测应为单值），按按钮 id 取先到者",
                                    api, existing, group);
                        }
                    }
                    return index;
                });
    }

    /**
     * api → (pageId, group)。D7 列侧兜底：X-Menu-Id 缺失/非法时用 api 反查所属页面。
     * <p>可行性来自 E3 单值实测；下列情形一律返回 {@code Mono.empty()}（= 反查不到，调用方 fail-open，D9）：
     * <ul>
     *   <li>api 规范化不出（null/空白）；</li>
     *   <li>没有任何存活按钮登记该 api（0 个页面）；</li>
     *   <li>登记该 api 的按钮跨 &gt;1 个父节点，或该父节点不是存活的 menu_type=2 页面（异常数据不猜）；</li>
     *   <li>登记该 api 的按钮全部无权限码，或归属跨多个组（派生不出唯一组）。</li>
     * </ul>
     *
     * @param api 请求路径（允许带 HTTP 方法前缀），允许 null
     * @return 唯一归属 (页面 id, 实体组)；反查不到唯一归属为 {@code Mono.empty()}
     */
    public Mono<ApiOwner> resolveByApi(String api) {
        String normalized = normalizeApi(api);
        if (normalized == null) {
            return Mono.empty();
        }
        return r2dbcEntityTemplate.select(SysMenuEntity.class)
                .matching(Query.query(Criteria.where("api").is(normalized)
                        .and("menuType").is(MENU_TYPE_BUTTON).and("deleteStatus").is(false)))
                .all()
                .collectList()
                .flatMap(buttons -> {
                    if (buttons.isEmpty()) {
                        return Mono.empty();
                    }
                    Set<Long> pageIds = buttons.stream()
                            .map(SysMenuEntity::getParentId)
                            .filter(Objects::nonNull)
                            .collect(Collectors.toCollection(LinkedHashSet::new));
                    if (pageIds.size() != 1) {
                        log.warn("api {} 归属跨 {} 个页面，E3 单值前提被破坏，按反查不到处理", normalized, pageIds.size());
                        return Mono.empty();
                    }
                    Long pageId = pageIds.iterator().next();
                    Set<String> groups = buttons.stream()
                            .map(button -> groupOfPermission(button.getPermission()))
                            .filter(Objects::nonNull)
                            .collect(Collectors.toCollection(LinkedHashSet::new));
                    if (groups.size() != 1) {
                        return Mono.empty();
                    }
                    String group = groups.iterator().next();
                    return isLivePage(pageId).map(ownerPageId -> new ApiOwner(ownerPageId, group));
                });
    }

    /**
     * 孤儿组判定（D3）：规则行里的组名已不在该页当前派生出的组集合中 → {@code true}。
     * <p>运行期一律 fail-open（D9 同口径：不剔除、全部可见），配置台标注"该组已无接口，请重新配置"；
     * 组名漂移的成因是管理员改权限码（本需求不引入组名字典表，故不给组名做别名/迁移）。
     * <p>{@code entityGroup} 为 null/空白（DDL D2 的 {@code entity_group DEFAULT ''} 历史行）→ 同样 {@code true}；
     * {@code derivedGroups} 为 null/空集合（该页当前无组）→ 任何规则组都是孤儿。比较用精确匹配（组名已由
     * {@link #groupOfPermission(String)} 规范化，规则行仅额外 trim）。
     *
     * @param entityGroup   规则行里的组名
     * @param derivedGroups 该页当前派生出的组集合（{@link #entityGroups(Long)} 的组名投影）
     * @return true = 孤儿组（不参与剔列）
     */
    public boolean isOrphanGroup(String entityGroup, Set<String> derivedGroups) {
        if (entityGroup == null || entityGroup.isBlank()) {
            return true;
        }
        if (derivedGroups == null || derivedGroups.isEmpty()) {
            return true;
        }
        return !derivedGroups.contains(entityGroup.trim());
    }

    /**
     * 该页按钮集合：{@code parentId = pageId and menuType = 3 and deleteStatus = false}
     * （与现行 {@code ColumnScopeResolver} 取法一致；实测 109 个按钮全部直接挂在页面下，无中间层）。
     */
    private Flux<SysMenuEntity> loadButtons(Long pageId) {
        if (pageId == null) {
            return Flux.empty();
        }
        return r2dbcEntityTemplate.select(SysMenuEntity.class)
                .matching(Query.query(Criteria.where("parentId").is(pageId)
                        .and("menuType").is(MENU_TYPE_BUTTON).and("deleteStatus").is(false)))
                .all();
    }

    /**
     * 父节点是否为存活的页面节点（menu_type=2）——D7 兜底结果必须是页面，不能是目录或按钮。
     */
    private Mono<Long> isLivePage(Long pageId) {
        if (pageId == null) {
            return Mono.empty();
        }
        return r2dbcEntityTemplate.select(SysMenuEntity.class)
                .matching(Query.query(Criteria.where("id").is(pageId)
                        .and("menuType").is(MENU_TYPE_PAGE).and("deleteStatus").is(false)))
                .all()
                .collectList()
                .flatMap(pages -> pages.size() == 1 ? Mono.just(pageId) : Mono.empty());
    }

    /**
     * 按钮按 id 升序（决定 apiGroupIndex 的遍历顺序，保证输出可复现）。
     */
    private List<SysMenuEntity> sortedById(List<SysMenuEntity> buttons) {
        return buttons.stream()
                .sorted(Comparator.comparing(SysMenuEntity::getId, Comparator.nullsLast(Comparator.naturalOrder())))
                .toList();
    }
}
