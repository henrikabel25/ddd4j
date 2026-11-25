package com.ddd4j.application.service.permissionColumn;

import com.ddd4j.application.service.permissionColumn.dto.PermissionColumnRuleCommand;
import com.ddd4j.application.service.permissionColumn.dto.SaveMenuRulesCommand;
import com.ddd4j.application.service.permissionMenu.MenuScopeValidator;
import com.ddd4j.application.service.role.OwnerRoleChecker;
import com.ddd4j.domain.auth.ReactiveSecurityUtils;
import com.ddd4j.domain.menu.exception.MenuPermissionDeniedException;
import com.ddd4j.domain.permissionColumn.ColumnRuleAction;
import com.ddd4j.domain.permissionColumn.ColumnRuleCoordinate;
import com.ddd4j.domain.permissionColumn.DeletePermissionColumnRuleDomainService;
import com.ddd4j.domain.permissionColumn.PermissionColumnRuleBasicInfo;
import com.ddd4j.domain.permissionColumn.PermissionColumnRuleDomain;
import com.ddd4j.domain.permissionColumn.PermissionColumnRuleDomainFactory;
import com.ddd4j.domain.permissionColumn.PermissionColumnRuleDomainRepository;
import com.ddd4j.domain.permissionColumn.PermissionColumnRuleId;
import com.ddd4j.domain.permissionColumn.RestorePermissionColumnRuleDomainService;
import com.ddd4j.domain.permissionColumn.WipePermissionColumnRuleDomainService;
import com.ddd4j.domain.permissionColumn.exception.PermissionColumnNotFoundException;
import com.ddd4j.domain.permissionColumn.exception.PermissionColumnRequiredFieldMissingException;
import com.ddd4j.domain.permissionColumn.exception.PermissionColumnRuleDuplicateException;
import com.ddd4j.domain.permissionColumn.exception.PermissionColumnTargetClassInvalidException;
import com.ddd4j.domain.permissionColumn.exception.PermissionColumnVersionConflictException;
import com.ddd4j.infrastructure.cache.util.ReactiveRedisCacheHelper;
import com.ddd4j.infrastructure.persistence.entity.PermissionColumnRuleEntity;
import com.ddd4j.infrastructure.persistence.r2dbc.PermissionColumnRuleRepository;
import com.ddd4j.infrastructure.persistence.r2dbc.SysMenuRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 列权限规则写路径（Permission 上下文，子域 1 列规则配置 + 子域 13 级联清理）。
 *
 * <h2>坐标 = 数据类 × 动作 × 主体组（C-1，D1/D18）</h2>
 * 一份数据（{@code target_class}）的三个动作（{@code READ}/{@code CREATE}/{@code UPDATE}）各一份独立黑名单，
 * 互不蕴含；同一 (数据类, 动作) 下每条规则行由自己的<b>主体组指纹</b>定位（{@link RuleSubjectFingerprint}）。
 * 页面菜单与实体组不再是坐标，保存路径不再校验页面节点、不再派生组集合。
 *
 * <h2>保存校验（拒绝分支全在服务端，不只前端拦）</h2>
 * <ol>
 *   <li>类名形式合法且在扫描清单里（1972）、动作在三值内（1973）——清单是内存产物 {@link ScanBaseline}，不查库；</li>
 *   <li>屏蔽字段属于该数据类（1974）；空清单 = 一个都不叉 = 全部可见（D2/D20 黑名单语义）；</li>
 *   <li>必填字段与结构字段不许进屏蔽清单（D11/D6，配置台置灰的那批）：叉掉 {@code username} 会让新建必然失败、
 *       叉掉 {@code id} 会让乐观锁失效，落库只会造出一条永远用不了的规则 → 直接拒绝，缺哪些列哪些（1971）；</li>
 *   <li>五个主体列至少一列非空、同维度内 id 不重复（值对象把守）；</li>
 *   <li>同一 (数据类, 动作) 下不允许两条规则的主体组指纹相同（1968）——它们会给出互相矛盾的屏蔽集，
 *       运行期取并集还是取后写的那条都说不清。</li>
 * </ol>
 * 入参 {@code rules} 为空集 = "清空该主体组"，②③照常走（没有内容可校），⑤不参与自身判重。
 *
 * <h2>写粒度与并发（D15）</h2>
 * {@link #saveByMenu(SaveMenuRulesCommand)} = 按 <b>(数据类, 动作, 主体组)</b> 整组替换：
 * 事务内首个语句是这批行的 {@code SELECT ... FOR UPDATE}（新坐标下不再锁 {@code sys_menu} 页面行），
 * 锁内重算该组版本戳 {@link RuleVersionStamp} 与入参比对，不一致即并发冲突回滚（V21，前端据此刷新该卡片）。
 *
 * <h2>ADMIN 豁免口径不变</h2>
 * 保存侧不新增角色门禁（入口仍是既有权限码）；运行期 ADMIN 全可见在读取侧，不在本类。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PermissionColumnRuleCommandService {

    private final PermissionColumnRuleDomainRepository permissionColumnRuleDomainRepository;

    private final PermissionColumnRuleDomainFactory permissionColumnRuleDomainFactory;

    private final DeletePermissionColumnRuleDomainService deletePermissionColumnRuleDomainService;

    private final RestorePermissionColumnRuleDomainService restorePermissionColumnRuleDomainService;

    private final WipePermissionColumnRuleDomainService wipePermissionColumnRuleDomainService;

    private final PermissionColumnRuleRepository permissionColumnRuleRepository;

    private final ReactiveRedisCacheHelper reactiveRedisCacheHelper;

    private final ScanBaseline scanBaseline;

    private final RuleSubjectFingerprint fingerprint;

    private final MenuScopeValidator menuScopeValidator;

    private final OwnerRoleChecker ownerRoleChecker;

    private final SysMenuRepository sysMenuRepository;

    private final ColumnInventoryScanner columnInventoryScanner;

    /**
     * 「刷新数据清单」（D24，序号 13）：owner 专属 + 单例加锁重扫。
     * <p>双重校验（03-UI稿 §5）：按钮码 {@code sys:columnPermission:refresh} 把入口，
     * 这里再服务端判 {@code sys_role.owner_status}（与 {@code saveByRole} 的 D21① 同一口径），
     * 非 owner 一律 {@link AccessDeniedException}（网关转 403）。
     */
    public Mono<String> refreshBaseline() {
        return ReactiveSecurityUtils.getCurrentUserId()
                .flatMap(ownerRoleChecker::hasOwnerRole)
                .flatMap(isOwner -> {
                    if (!Boolean.TRUE.equals(isOwner)) {
                        return Mono.error(new AccessDeniedException("Only owner roles can refresh the column inventory"));
                    }
                    return columnInventoryScanner.refreshExclusive()
                            .map(result -> "数据清单已刷新：View " + result.viewCount()
                                    + " 个、Command " + result.commandCount() + " 个");
                });
    }

    /**
     * 单条新增（通用 CRUD 入口，配置台走 {@link #saveByMenu}）：同样过清单与字段面校验，
     * 否则通用端点能绕过配置台写出运行期永不生效的脏规则。
     */
    public Mono<Long> create(PermissionColumnRuleCommand command) {
        return Mono.defer(() -> {
            PermissionColumnRuleBasicInfo basicInfo = toBasicInfo(command.getTargetClass(), command.getAction(),
                    command.getRoleIds(), command.getDeptIds(), command.getDeptTreeIds(), command.getPostIds(),
                    command.getUserIds(), command.getExcludedFields());
            validateAgainstBaseline(basicInfo.coordinate(), List.of(basicInfo));
            return permissionColumnRuleRepository.findByTargetClassAndDeleteStatus(basicInfo.targetClass(), false)
                    .collectList()
                    .map(rows -> {
                        requireSubjectKeyFree(takenKeys(rows, basicInfo.action(), Set.of()), List.of(basicInfo));
                        return basicInfo;
                    });
        }).flatMap(this::newDomain)
                .flatMap(domain -> permissionColumnRuleDomainRepository.save(domain))
                .flatMap(id -> invalidateGrantCaches().thenReturn(id));
    }

    /**
     * 单条更新（通用 CRUD 入口）：本行内容替换，坐标随入参变更并同样校验（改数据类 = 换到另一组规则里）。
     * 指纹判重时排除自己那一行：主体一改新旧指纹本就不同，拿旧指纹挡自己会误拒。
     */
    public Mono<Void> update(PermissionColumnRuleCommand command) {
        return Mono.defer(() -> {
            PermissionColumnRuleBasicInfo basicInfo = toBasicInfo(command.getTargetClass(), command.getAction(),
                    command.getRoleIds(), command.getDeptIds(), command.getDeptTreeIds(), command.getPostIds(),
                    command.getUserIds(), command.getExcludedFields());
            validateAgainstBaseline(basicInfo.coordinate(), List.of(basicInfo));
            return permissionColumnRuleDomainRepository.load(new PermissionColumnRuleId(command.getId()))
                    .switchIfEmpty(Mono.error(new PermissionColumnNotFoundException()))
                    .flatMap(domain -> permissionColumnRuleRepository
                            .findByTargetClassAndDeleteStatus(basicInfo.targetClass(), false)
                            .collectList()
                            .doOnNext(rows -> requireSubjectKeyFree(takenKeys(rows, basicInfo.action(),
                                    Set.of(domain.getPermissionColumnRuleId().value())), List.of(basicInfo)))
                            .thenReturn(domain))
                    .flatMap(domain -> {
                        domain.update(basicInfo);
                        return permissionColumnRuleDomainRepository.save(domain);
                    });
        }).then(invalidateGrantCaches());
    }

    private Mono<PermissionColumnRuleDomain> newDomain(PermissionColumnRuleBasicInfo basicInfo) {
        PermissionColumnRuleDomain domain = permissionColumnRuleDomainFactory.newInstance(basicInfo);
        domain.create();
        return Mono.just(domain);
    }

    /**
     * 按 <b>(数据类, 动作, 主体组)</b> 整组保存规则集合（D15）：该组规则行的全量替换
     * （新增规则插入、消失规则物理删除、内容变化更新），写路径穿领域对象。
     * <p>端点名与入参类名沿用 {@code saveByMenu}（F7 §7.2 明确不改名），但入参里已经没有菜单了。
     * <p>乐观锁：事务内先 {@code SELECT id ... FOR UPDATE} 锁住该 (数据类, 动作) 的行集合，
     * 再重算<b>本次要替换的那个主体组</b>的版本戳与入参 {@code version} 比对，不一致即并发冲突回滚（V21）。
     * <p>D21② 数据类上界：非 owner 只能配置自己有权访问的页面下的数据类。owner 豁免此检查。
     */
    @Transactional(rollbackFor = Exception.class)
    public Mono<Void> saveByMenu(Long menuId, SaveMenuRulesCommand command) {
        return checkD21UpperBound(menuId, command.getTargetClass())
                .then(Mono.defer(() -> {
            ColumnRuleCoordinate coordinate = ColumnRuleCoordinate.of(command.getTargetClass(), command.getAction());
            List<SaveMenuRulesCommand.RuleItem> rules = command.getRules() == null ? List.of() : command.getRules();

            Set<Long> seenIds = new HashSet<>();
            for (SaveMenuRulesCommand.RuleItem rule : rules) {
                if (rule.getId() != null && !seenIds.add(rule.getId())) {
                    return Mono.error(new PermissionColumnRuleDuplicateException());
                }
            }

            // 先构造全部期望值：任何一条违反值对象不变量（无主体/重复主体/非法屏蔽字段）即整体失败，不落半套
            List<PermissionColumnRuleBasicInfo> desiredList = new ArrayList<>();
            for (SaveMenuRulesCommand.RuleItem rule : rules) {
                desiredList.add(toBasicInfo(coordinate, rule));
            }
            validateAgainstBaseline(coordinate, desiredList);

            Map<Long, PermissionColumnRuleBasicInfo> desiredById = new HashMap<>();
            List<PermissionColumnRuleBasicInfo> desiredNew = new ArrayList<>();
            for (int i = 0; i < rules.size(); i++) {
                PermissionColumnRuleBasicInfo basicInfo = desiredList.get(i);
                Long id = rules.get(i).getId();
                if (id == null) {
                    desiredNew.add(basicInfo);
                } else {
                    desiredById.put(id, basicInfo);
                }
            }

            return permissionColumnRuleRepository
                    // 行锁必须是事务内首个语句：并发事务在此排队，先到者提交后后到者的读才包含其写入
                    .lockIdsByTargetClassAndAction(coordinate.targetClass(), coordinate.action().name()).collectList()
                    .then(permissionColumnRuleRepository
                            .findByTargetClassAndDeleteStatus(coordinate.targetClass(), false).collectList())
                    .flatMap(rowsOf -> {
                        List<PermissionColumnRuleEntity> groupRows = fingerprint.groupRows(rowsOf,
                                coordinate.action(), command.getSubjectKey());
                        if (!RuleVersionStamp.of(groupRows).equals(command.getVersion())) {
                            return Mono.<Void>error(new PermissionColumnVersionConflictException());
                        }
                        // 同数据类同动作、但不属于本次替换范围的行：整组替换不动它们，只参与指纹判重
                        Set<Long> groupIds = new HashSet<>();
                        groupRows.forEach(row -> groupIds.add(row.getId()));
                        Set<String> taken = takenKeys(rowsOf, coordinate.action(), groupIds);
                        requireSubjectKeyFree(taken, desiredList);
                        return Flux.fromIterable(groupRows)
                                .map(PermissionColumnRuleEntity::getId)
                                .flatMap(id -> permissionColumnRuleDomainRepository.load(new PermissionColumnRuleId(id))
                                        .switchIfEmpty(Mono.empty()))
                                .collectList()
                                .flatMap(existing -> replaceGroup(desiredById, desiredNew, existing));
                    });
        })).then(invalidateGrantCaches());
    }

    /**
     * D21② 数据类上界检查：非 owner 只能配置自己有权访问的页面下的数据类。
     * <p>检查逻辑：
     * <ol>
     *   <li>owner 角色豁免，直接放行</li>
     *   <li>获取 targetClass 所属的页面路径集合</li>
     *   <li>对每个页面路径，查找对应的 menuId</li>
     *   <li>检查当前用户是否有权访问至少一个页面</li>
     *   <li>无权访问任何页面 → 1207 拒绝</li>
     * </ol>
     */
    private Mono<Void> checkD21UpperBound(Long menuId, String targetClass) {
        return ReactiveSecurityUtils.getCurrentUserId()
                .flatMap(ownerRoleChecker::hasOwnerRole)
                .flatMap(isOwner -> {
                    if (Boolean.TRUE.equals(isOwner)) {
                        return Mono.empty();
                    }
                    return checkTargetClassAccess(targetClass);
                });
    }

    /**
     * 检查当前用户是否有权访问 targetClass 所属的至少一个页面。
     */
    private Mono<Void> checkTargetClassAccess(String targetClass) {
        Set<String> pagePaths = scanBaseline.pagePathsOf(targetClass);
        if (pagePaths.isEmpty()) {
            return Mono.empty();
        }
        return Flux.fromIterable(pagePaths)
                .flatMap(pagePath -> sysMenuRepository.findByComponentAndMenuTypeAndDeleteStatus(pagePath, 2, false))
                .flatMap(menu -> menuScopeValidator.isAuthorizedForCurrentUser(menu.getId()))
                .filter(authorized -> authorized)
                .hasElements()
                .flatMap(hasAccess -> {
                    if (Boolean.TRUE.equals(hasAccess)) {
                        return Mono.<Void>empty();
                    }
                    return Mono.error(new MenuPermissionDeniedException());
                });
    }

    /**
     * 级联清理：角色被删除/还原/彻底删除时，从全部规则的角色主体里移除这些 id；
     * 移除后五个主体列全空的规则违反"至少一个主体"不变量，物理删除。引用清除不可逆，还原路径调用为幂等兜底。
     */
    public Mono<Void> cascadeRemoveRoleIds(List<Long> roleIds) {
        return cascadeRemoveSubjects(roleIds, SubjectDimension.ROLE);
    }

    /**
     * 级联清理：部门被删除/彻底删除时，从规则里同时摘掉 {@code dept_ids} 与 {@code dept_tree_ids} 里的该部门 ——
     * 后者存的是"部门以及以下"的根部门 id，部门本身没了还留着根 id，展开出来是空集，
     * 但这条规则的行范围意图已经无法解释，留着只会让下次重建同 id 部门时静默复活授权。
     */
    public Mono<Void> cascadeRemoveDeptIds(List<Long> deptIds) {
        return cascadeRemoveSubjects(deptIds, SubjectDimension.DEPT);
    }

    /**
     * 级联清理：岗位被删除/彻底删除时，从全部规则的岗位主体中移除这些岗位 id。
     */
    public Mono<Void> cascadeRemovePostIds(List<Long> postIds) {
        return cascadeRemoveSubjects(postIds, SubjectDimension.POST);
    }

    /**
     * 级联清理：用户被删除/彻底删除时，从全部规则的用户主体中移除这些用户 id。
     */
    public Mono<Void> cascadeRemoveUserIds(List<Long> userIds) {
        return cascadeRemoveSubjects(userIds, SubjectDimension.USER);
    }

    /**
     * 级联清理（子域 13 / <b>D17</b>）：删除<b>页面</b>节点时物理删除 {@code menu_id} 引用它的列规则。
     * <p>坐标换成 (数据类, 动作) 之后新行不再写 {@code menu_id}（值为 NULL，永远匹配不上这个集合），
     * 所以本方法实际只可能命中迁移前的老规则行 —— 保留是为了让老行随页面删除一起清掉，
     * 也保住"删页面不会误删别人的规则"这个新口径（新规则按数据类挂靠，删一个页面不该牵连另一些页面的规则）。
     */
    public Mono<Void> cascadeWipeByMenuIds(List<Long> menuIds) {
        if (CollectionUtils.isEmpty(menuIds)) {
            return Mono.empty();
        }
        return permissionColumnRuleRepository.findByMenuIdIn(menuIds)
                .filter(fingerprint::hasCoordinate)
                .map(PermissionColumnRuleEntity::getId)
                .collectList()
                .flatMap(ids -> ids.isEmpty() ? Mono.empty() : wipePermissionColumnRuleDomainService.wipeByIds(ids))
                .then(invalidateGrantCaches());
    }

    /**
     * 主体维度：级联清理时定位要清除的主体列。
     */
    private enum SubjectDimension {
        ROLE, DEPT, POST, USER
    }

    /**
     * 从全部规则（含已软删，避免还原后复活失效引用）的指定主体列中移除主体 id，
     * 读写走领域仓储的实体 JSON 映射；移除后主体全空的规则物理删除，最后失效相关缓存。
     * <p>没有数据类坐标的老行（{@code target_class} 空串）跳过：值对象不接受它们（构造即抛 1972，
     * 整个级联事务回滚），而它们在运行期本就 fail-open 不剔列，留删对业务无影响。
     */
    private Mono<Void> cascadeRemoveSubjects(List<Long> subjectIds, SubjectDimension dimension) {
        if (CollectionUtils.isEmpty(subjectIds)) {
            return Mono.empty();
        }
        Set<Long> removedIds = new HashSet<>(subjectIds);
        return permissionColumnRuleRepository.findAll()
                .filter(fingerprint::hasCoordinate)
                .map(PermissionColumnRuleEntity::getId)
                .collectList()
                .flatMapMany(Flux::fromIterable)
                .flatMap(id -> permissionColumnRuleDomainRepository.load(new PermissionColumnRuleId(id))
                        .switchIfEmpty(Mono.empty()))
                .collectList()
                .flatMap(domains -> {
                    List<Mono<?>> ops = new ArrayList<>();
                    List<Long> wipeIds = new ArrayList<>();
                    for (PermissionColumnRuleDomain domain : domains) {
                        PermissionColumnRuleBasicInfo info = domain.getPermissionColumnRuleBasicInfo();
                        List<Long> roleIds = new ArrayList<>(info.roleIds());
                        List<Long> deptIds = new ArrayList<>(info.deptIds());
                        List<Long> deptTreeIds = new ArrayList<>(info.deptTreeIds());
                        List<Long> postIds = new ArrayList<>(info.postIds());
                        List<Long> userIds = new ArrayList<>(info.userIds());
                        List<List<Long>> targets = switch (dimension) {
                            case ROLE -> List.of(roleIds);
                            case DEPT -> List.of(deptIds, deptTreeIds);
                            case POST -> List.of(postIds);
                            case USER -> List.of(userIds);
                        };
                        if (targets.stream().allMatch(list -> list.stream().noneMatch(removedIds::contains))) {
                            continue;
                        }
                        targets.forEach(list -> list.removeIf(removedIds::contains));
                        if (roleIds.isEmpty() && deptIds.isEmpty() && deptTreeIds.isEmpty()
                                && postIds.isEmpty() && userIds.isEmpty()) {
                            // 聚合不变量：不允许无主体的规则 → 物理删除
                            wipeIds.add(domain.getPermissionColumnRuleId().value());
                        } else {
                            domain.update(new PermissionColumnRuleBasicInfo(info.coordinate(),
                                    roleIds, deptIds, deptTreeIds, postIds, userIds, info.excludedFields()));
                            ops.add(permissionColumnRuleDomainRepository.save(domain));
                        }
                    }
                    if (!wipeIds.isEmpty()) {
                        ops.add(wipePermissionColumnRuleDomainService.wipeByIds(wipeIds));
                    }
                    return Flux.concat(ops).then();
                })
                .then(invalidateGrantCaches());
    }

    /**
     * 规则变更后失效相关缓存：列级范围解析缓存（col:scope 前缀）、用户鉴权缓存与菜单树缓存。
     * <p>基线缓存（{@code col:baseline:v1}）不在此列：它是扫描产物、不是授权结果，规则改动不该重扫代码。
     */
    private Mono<Void> invalidateGrantCaches() {
        return reactiveRedisCacheHelper.deleteCache("col:scope:*").onErrorResume(e -> Mono.empty())
                .then(reactiveRedisCacheHelper.deleteCache("user:*:menuWithPermissions").onErrorResume(e -> Mono.empty()))
                .then(reactiveRedisCacheHelper.deleteCache("user:*:menuWithoutPermissions").onErrorResume(e -> Mono.empty()))
                .then(reactiveRedisCacheHelper.deleteCache("auth:user:detail:*").onErrorResume(e -> Mono.empty()));
    }

    // ------------------------------------------------------------------ 构造与校验

    private PermissionColumnRuleBasicInfo toBasicInfo(String targetClass, String action, List<Long> roleIds,
                                                      List<Long> deptIds, List<Long> deptTreeIds, List<Long> postIds,
                                                      List<Long> userIds, List<String> excludedFields) {
        return PermissionColumnRuleBasicInfo.of(targetClass, action, roleIds, deptIds, deptTreeIds, postIds,
                userIds, excludedFields);
    }

    private PermissionColumnRuleBasicInfo toBasicInfo(ColumnRuleCoordinate coordinate,
                                                      SaveMenuRulesCommand.RuleItem rule) {
        return new PermissionColumnRuleBasicInfo(coordinate, rule.getRoleIds(), rule.getDeptIds(),
                rule.getDeptTreeIds(), rule.getPostIds(), rule.getUserIds(),
                coordinate.excludedFields(rule.getExcludedFields()));
    }

    /**
     * 校验 ①②③：坐标在扫描清单内（类名形式与动作三值已由值对象把过）、屏蔽字段属于该数据类（1974）、
     * 必填与结构字段没被打叉（1971）。三份判据读同一份扫描产物（{@link ScanBaseline}），不查库、不派生第二份字段清单。
     */
    private void validateAgainstBaseline(ColumnRuleCoordinate coordinate,
                                        List<PermissionColumnRuleBasicInfo> desiredList) {
        coordinate.requireKnownIn(scanBaseline.knownClassNames());
        ScannedClass scanned = scanBaseline.scanned(coordinate.targetClass())
                .orElseThrow(() -> new PermissionColumnTargetClassInvalidException(coordinate.targetClass()));
        Set<String> neverExcludable = new LinkedHashSet<>(scanned.structFields());
        neverExcludable.addAll(scanned.requiredFields());
        for (PermissionColumnRuleBasicInfo basicInfo : desiredList) {
            basicInfo.excludedFields().requireBelongTo(scanned.fieldNamesAsSet());
            Set<String> offended = new LinkedHashSet<>(basicInfo.excludedFieldNames());
            offended.retainAll(neverExcludable);
            if (!offended.isEmpty()) {
                throw new PermissionColumnRequiredFieldMissingException(coordinate.targetClass(), offended);
            }
        }
    }

    /**
     * 该数据类同动作、且不在本次替换范围内的行所占用的主体组指纹（校验 ⑤ 的比对集）。
     *
     * @param exceptIds 本次正要覆盖的行 id，它们占的指纹不算冲突
     */
    private Set<String> takenKeys(List<PermissionColumnRuleEntity> rows, ColumnRuleAction action, Set<Long> exceptIds) {
        Set<String> taken = new LinkedHashSet<>();
        for (PermissionColumnRuleEntity row : rows) {
            if (exceptIds.contains(row.getId()) || !action.name().equals(trimmed(row.getAction()))) {
                continue;
            }
            taken.add(fingerprint.of(row));
        }
        return taken;
    }

    /**
     * 校验 ⑤：同 (数据类, 动作) 下主体组指纹唯一，撞车即 1968 ——
     * 两条主体相同的规则会给出互相矛盾的屏蔽集，运行期取并集还是取后写的那条都说不清。
     */
    private void requireSubjectKeyFree(Set<String> taken, List<PermissionColumnRuleBasicInfo> desiredList) {
        Set<String> keys = new HashSet<>(taken);
        for (PermissionColumnRuleBasicInfo basicInfo : desiredList) {
            if (!keys.add(basicInfo.subjectKey())) {
                throw new PermissionColumnRuleDuplicateException();
            }
        }
    }

    private static String trimmed(String raw) {
        return raw == null ? "" : raw.trim();
    }

    /**
     * 整组替换的落库面：新增插入、内容变化更新、消失的撤销（物理删除，软删无意义且占查询）。
     */
    private Mono<Void> replaceGroup(Map<Long, PermissionColumnRuleBasicInfo> desiredById,
                                    List<PermissionColumnRuleBasicInfo> desiredNew,
                                    List<PermissionColumnRuleDomain> existing) {
        Map<Long, PermissionColumnRuleDomain> existingById = new HashMap<>();
        for (PermissionColumnRuleDomain domain : existing) {
            existingById.put(domain.getPermissionColumnRuleId().value(), domain);
        }
        List<Mono<?>> ops = new ArrayList<>();

        for (PermissionColumnRuleBasicInfo basicInfo : desiredNew) {
            PermissionColumnRuleDomain domain = permissionColumnRuleDomainFactory.newInstance(basicInfo);
            domain.create();
            ops.add(permissionColumnRuleDomainRepository.save(domain));
        }

        for (Map.Entry<Long, PermissionColumnRuleBasicInfo> entry : desiredById.entrySet()) {
            PermissionColumnRuleDomain current = existingById.get(entry.getKey());
            if (current == null) {
                return Mono.error(new PermissionColumnNotFoundException());
            }
            if (!entry.getValue().equals(current.getPermissionColumnRuleBasicInfo())) {
                current.update(entry.getValue());
                ops.add(permissionColumnRuleDomainRepository.save(current));
            }
        }

        List<Long> revokedIds = existing.stream()
                .map(domain -> domain.getPermissionColumnRuleId().value())
                .filter(id -> !desiredById.containsKey(id))
                .toList();
        if (!revokedIds.isEmpty()) {
            ops.add(wipePermissionColumnRuleDomainService.wipeByIds(revokedIds));
        }
        return Flux.concat(ops).then();
    }

    public Mono<Void> delete(List<Long> ids) {
        return deletePermissionColumnRuleDomainService.deleteByIds(ids);
    }

    public Mono<Void> restore(List<Long> ids) {
        return restorePermissionColumnRuleDomainService.restoreByIds(ids);
    }

    public Mono<Void> wipe(List<Long> ids) {
        return wipePermissionColumnRuleDomainService.wipeByIds(ids);
    }
}
