package com.ddd4j.application.service.permissionColumn;

import com.ddd4j.application.service.permissionColumn.dto.PermissionColumnRuleCommand;
import com.ddd4j.application.service.permissionColumn.dto.SaveMenuRulesCommand;
import com.ddd4j.application.service.permissionMenu.MenuScopeValidator;
import com.ddd4j.domain.permissionColumn.DeletePermissionColumnRuleDomainService;
import com.ddd4j.domain.permissionColumn.PermissionColumnRuleBasicInfo;
import com.ddd4j.domain.permissionColumn.PermissionColumnRuleDomain;
import com.ddd4j.domain.permissionColumn.PermissionColumnRuleDomainFactory;
import com.ddd4j.domain.permissionColumn.PermissionColumnRuleDomainRepository;
import com.ddd4j.domain.permissionColumn.PermissionColumnRuleId;
import com.ddd4j.domain.permissionColumn.RestorePermissionColumnRuleDomainService;
import com.ddd4j.domain.permissionColumn.WipePermissionColumnRuleDomainService;
import com.ddd4j.domain.permissionColumn.exception.PermissionColumnMenuIdNullException;
import com.ddd4j.domain.permissionColumn.exception.PermissionColumnMenuNotPageException;
import com.ddd4j.domain.permissionColumn.exception.PermissionColumnMenuNotFoundException;
import com.ddd4j.domain.permissionColumn.exception.PermissionColumnEntityGroupNotAllowedException;
import com.ddd4j.domain.permissionColumn.exception.PermissionColumnNotFoundException;
import com.ddd4j.domain.permissionColumn.exception.PermissionColumnRequiredFieldMissingException;
import com.ddd4j.domain.permissionColumn.exception.PermissionColumnRuleDuplicateException;
import com.ddd4j.domain.permissionColumn.exception.PermissionColumnVersionConflictException;
import com.ddd4j.infrastructure.cache.util.ReactiveRedisCacheHelper;
import com.ddd4j.infrastructure.persistence.entity.PermissionColumnRuleEntity;
import com.ddd4j.infrastructure.persistence.r2dbc.PermissionColumnRuleRepository;
import com.ddd4j.infrastructure.persistence.r2dbc.SysMenuRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 列权限规则写路径（Permission 上下文，子域 1 页面列规则配置 + 子域 13 级联清理）。
 *
 * <h2>坐标 = 页面 × 实体组（D1/D18）</h2>
 * {@code menu_id} 存<b>页面</b>节点 id（menu_type=2），{@code entity_group} 存权限码前两段派生的组名，
 * 白名单实际挂在 (页面, 组) 上（D1），同一 (页面, 组) 多条规则取并集。
 *
 * <h2>保存校验（D3 反转 + D11，四条拒绝分支全部在服务端，不只前端拦截）</h2>
 * <ol>
 *   <li><b>目标节点必须是页面</b>：{@link MenuScopeValidator#isPageNode(Long)}；按钮(3)/目录(1) 一律
 *       {@link PermissionColumnMenuNotPageException}。旧的"必须挂按钮"校验与
 *       {@code PermissionColumnMenuNotButtonException} 已删除（契约 C-6）。
 *       <b>刻意不用 {@code validate(menuId)}</b>：那含"当前用户在该页有 permission_row 授权行"的角色门禁，
 *       而保存者（ADMIN/DEVELOPER）在该页未必有授权行，会把合法保存误拒（批 2 Agent 4 的纠正）。</li>
 *   <li><b>组必须属于该页</b>：{@code entityGroup ∈ EntityGroupResolver.entityGroups(pageId)}，
 *       倒挂/未知组 {@link PermissionColumnEntityGroupNotAllowedException}，错误信息列出该页合法组集合（V30）。
 *       组名形式（空/畸形）由值对象 {@link PermissionColumnRuleBasicInfo} 把守 —— 空白组名落库会被运行期当
 *       孤儿组忽略，造成"规则存了但完全不生效"的静默失效，故值对象直接拒绝。</li>
 *   <li><b>主体四列至少一列非空</b>（D13 不变，值对象把守）。</li>
 *   <li><b>必填字段缺失即拒绝</b>（D11/V11）：逐条规则核对 {@link FieldLockMetadata#requiredFields(Long, String)}，
 *       缺哪些字段就列哪些。<b>结构字段（D6）不在此拒绝面</b>：它由读侧强制保留，勾不勾都可见，
 *       若因缺 {@code id} 拒保存只会误导管理员。</li>
 * </ol>
 * 入参 {@code rules} 为空集 = "清空该 (页面, 组) 的规则"，此时跳过 ②④（没有白名单可校，且孤儿组必须能被删干净 ——
 * 若照校组归属，权限码漂移产生的孤儿规则将永远删不掉）。① 与页面存在性照常校验。
 *
 * <h2>ADMIN 豁免口径与现状一致（第⑤条）</h2>
 * 保存侧<b>不</b>新增任何角色门禁（入口权限码仍是既有的 {@code sys:columnPermission:*}，无新增登记）；
 * 运行期 ADMIN 短路全可见由批 3 交付的 {@code ColumnScopeResolver.resolve} 首行保持原样（V14/V25）。
 *
 * <h2>写粒度与并发（D15）</h2>
 * {@link #saveByMenu(SaveMenuRulesCommand)} = 按 <b>(页面, 实体组)</b> 全量替换：新增插入、消失物理删、内容变化更新。
 * 版本戳 {@link RuleVersionStamp} 的<b>锁对象</b>由"该按钮的规则行集合"改为"该 (页面,组) 的规则行集合"
 * （组不参与 {@code SELECT ... FOR UPDATE}，行锁仍是那一条 sys_menu 页面行，避免同页不同组的并发保存互相踩）。
 * 戳不一致 → {@link PermissionColumnVersionConflictException}（V21，前端据此刷新该页面规则）。
 */
@Service
@RequiredArgsConstructor
public class PermissionColumnRuleCommandService {

    private final PermissionColumnRuleDomainRepository permissionColumnRuleDomainRepository;

    private final PermissionColumnRuleDomainFactory permissionColumnRuleDomainFactory;

    private final DeletePermissionColumnRuleDomainService deletePermissionColumnRuleDomainService;

    private final RestorePermissionColumnRuleDomainService restorePermissionColumnRuleDomainService;

    private final WipePermissionColumnRuleDomainService wipePermissionColumnRuleDomainService;

    private final PermissionColumnRuleRepository permissionColumnRuleRepository;

    private final SysMenuRepository sysMenuRepository;

    private final ReactiveRedisCacheHelper reactiveRedisCacheHelper;

    private final MenuScopeValidator menuScopeValidator;

    private final EntityGroupResolver entityGroupResolver;

    private final FieldLockMetadata fieldLockMetadata;

    /**
     * 单条新增（通用 CRUD 入口，配置台走 {@link #saveByMenu}）：同样过 D3/D11 全套校验，
     * 否则通用端点可以绕过不变量写出"非页面节点/未知组/缺必填"的脏规则。
     */
    public Mono<Long> create(PermissionColumnRuleCommand command) {
        return Mono.defer(() -> {
            Long pageId = requirePageId(command.getMenuId());
            String group = PermissionColumnRuleBasicInfo.requireGroup(command.getEntityGroup());
            PermissionColumnRuleBasicInfo basicInfo = new PermissionColumnRuleBasicInfo(pageId, group,
                    command.getRoleIds(), command.getDeptIds(), command.getPostIds(), command.getUserIds(),
                    command.getFieldRules());
            return validateScope(pageId, group, List.of(whitelistKeys(basicInfo)))
                    .then(Mono.fromCallable(() -> {
                        PermissionColumnRuleDomain domain = permissionColumnRuleDomainFactory.newInstance(basicInfo);
                        domain.create();
                        return domain;
                    }));
        }).flatMap(domain -> permissionColumnRuleDomainRepository.save(domain)
                .flatMap(id -> invalidateGrantCaches().thenReturn(id)));
    }

    /**
     * 单条更新（通用 CRUD 入口）：语义 = 该规则行的内容替换，坐标 (页面, 组) 随入参变更并同样校验。
     */
    public Mono<Void> update(PermissionColumnRuleCommand command) {
        return Mono.defer(() -> {
            Long pageId = requirePageId(command.getMenuId());
            String group = PermissionColumnRuleBasicInfo.requireGroup(command.getEntityGroup());
            PermissionColumnRuleBasicInfo basicInfo = new PermissionColumnRuleBasicInfo(pageId, group,
                    command.getRoleIds(), command.getDeptIds(), command.getPostIds(), command.getUserIds(),
                    command.getFieldRules());
            return validateScope(pageId, group, List.of(whitelistKeys(basicInfo)))
                    .then(permissionColumnRuleDomainRepository.load(new PermissionColumnRuleId(command.getId())))
                    .switchIfEmpty(Mono.error(new PermissionColumnNotFoundException()))
                    .flatMap(domain -> {
                        domain.update(basicInfo);
                        return permissionColumnRuleDomainRepository.save(domain);
                    });
        }).then(invalidateGrantCaches());
    }

    /**
     * 按 <b>(页面, 实体组)</b> 全量保存规则集合（D15）：该 (页面,组) 规则行的全量替换
     * （新增规则插入、消失规则物理删除、内容变化的更新），写路径穿领域对象。
     * <p>乐观锁：事务内先对<b>页面</b>菜单行 {@code SELECT ... FOR UPDATE} 串行化并发保存，
     * 再重算该 (页面,组) 规则集合版本戳与入参 version 比对，不一致即抛并发冲突异常回滚（V21）。
     */
    @Transactional(rollbackFor = Exception.class)
    public Mono<Void> saveByMenu(SaveMenuRulesCommand command) {
        return Mono.defer(() -> {
            Long pageId = requirePageId(command.getMenuId());
            String group = PermissionColumnRuleBasicInfo.requireGroup(command.getEntityGroup());
            List<SaveMenuRulesCommand.RuleItem> rules = command.getRules() == null ? List.of() : command.getRules();

            Set<Long> seenIds = new HashSet<>();
            for (SaveMenuRulesCommand.RuleItem rule : rules) {
                if (rule.getId() != null && !seenIds.add(rule.getId())) {
                    return Mono.error(new PermissionColumnRuleDuplicateException());
                }
            }

            // 先构造全部期望值：任何一条违反值对象不变量（无主体/重复主体/空 key 白名单）即整体失败
            Map<Long, PermissionColumnRuleBasicInfo> desiredById = new HashMap<>();
            List<PermissionColumnRuleBasicInfo> desiredNew = new ArrayList<>();
            for (SaveMenuRulesCommand.RuleItem rule : rules) {
                PermissionColumnRuleBasicInfo basicInfo = new PermissionColumnRuleBasicInfo(pageId, group,
                        rule.getRoleIds(), rule.getDeptIds(), rule.getPostIds(), rule.getUserIds(), rule.getFieldRules());
                if (rule.getId() == null) {
                    desiredNew.add(basicInfo);
                } else {
                    desiredById.put(rule.getId(), basicInfo);
                }
            }
            List<Set<String>> whitelists = desiredById.values().stream().map(this::whitelistKeys).toList();
            List<Set<String>> whitelistsAll = new ArrayList<>(whitelists);
            desiredNew.forEach(basicInfo -> whitelistsAll.add(whitelistKeys(basicInfo)));

            // 行锁必须是事务内首个语句：并发事务在此排队，先到者提交后后到者的快照才包含其写入。
            // 锁对象是页面菜单行（D15：组不参与锁），入参 menuId 的语义已随 D1 变为页面 id。
            return sysMenuRepository.lockByIdForUpdate(pageId)
                    .switchIfEmpty(Mono.error(new PermissionColumnMenuNotFoundException()))
                    .then(validateScope(pageId, group, whitelistsAll))
                    // 版本戳与全量替换的口径面 = 该 (页面,组) 的规则行集合（D15），不是整页
                    .then(permissionColumnRuleRepository.findByMenuIdAndEntityGroupAndDeleteStatus(pageId, group, false)
                            .collectList())
                    .flatMap(entities -> {
                        if (!RuleVersionStamp.of(entities).equals(command.getVersion())) {
                            return Mono.<Void>error(new PermissionColumnVersionConflictException());
                        }
                        return Flux.fromIterable(entities)
                                .flatMap(e -> permissionColumnRuleDomainRepository.load(new PermissionColumnRuleId(e.getId())))
                                .collectList()
                                .flatMap(existing -> {
                                    Map<Long, PermissionColumnRuleDomain> existingById = new HashMap<>();
                                    for (PermissionColumnRuleDomain domain : existing) {
                                        existingById.put(domain.getPermissionColumnRuleId().value(), domain);
                                    }

                                    List<Mono<?>> ops = new ArrayList<>();

                                    // 新增
                                    for (PermissionColumnRuleBasicInfo basicInfo : desiredNew) {
                                        PermissionColumnRuleDomain domain = permissionColumnRuleDomainFactory.newInstance(basicInfo);
                                        domain.create();
                                        ops.add(permissionColumnRuleDomainRepository.save(domain));
                                    }

                                    // 更新（内容变化的既有规则）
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

                                    // 消失的规则 = 撤销，物理删除（软删无意义且占查询）
                                    List<Long> revokedIds = existing.stream()
                                            .map(d -> d.getPermissionColumnRuleId().value())
                                            .filter(id -> !desiredById.containsKey(id))
                                            .toList();
                                    if (!revokedIds.isEmpty()) {
                                        ops.add(wipePermissionColumnRuleDomainService.wipeByIds(revokedIds));
                                    }

                                    return Flux.concat(ops).then();
                                });
                    });
        }).then(invalidateGrantCaches());
    }

    /**
     * 级联清理：角色被删除/还原/彻底删除时，从全部规则的 role_ids 主体中移除这些角色 id；
     * 移除后四个主体列全空的规则违反"至少一个主体"不变量，物理删除。引用清除不可逆，还原路径调用为幂等兜底。
     */
    public Mono<Void> cascadeRemoveRoleIds(List<Long> roleIds) {
        return cascadeRemoveSubjects(roleIds, SubjectDimension.ROLE);
    }

    /**
     * 级联清理：部门被删除/彻底删除时，从全部规则的 dept_ids 主体中移除这些部门 id；
     * 移除后四个主体列全空的规则物理删除。
     */
    public Mono<Void> cascadeRemoveDeptIds(List<Long> deptIds) {
        return cascadeRemoveSubjects(deptIds, SubjectDimension.DEPT);
    }

    /**
     * 级联清理：岗位被删除/彻底删除时，从全部规则的 post_ids 主体中移除这些岗位 id；
     * 移除后四个主体列全空的规则物理删除。
     */
    public Mono<Void> cascadeRemovePostIds(List<Long> postIds) {
        return cascadeRemoveSubjects(postIds, SubjectDimension.POST);
    }

    /**
     * 级联清理：用户被删除/彻底删除时，从全部规则的 user_ids 主体中移除这些用户 id；
     * 移除后四个主体列全空的规则物理删除。
     */
    public Mono<Void> cascadeRemoveUserIds(List<Long> userIds) {
        return cascadeRemoveSubjects(userIds, SubjectDimension.USER);
    }

    /**
     * 级联清理（子域 13 / <b>D17</b>）：删除<b>页面</b>节点时物理删除引用它的列规则。
     * <p><b>删按钮不再删规则，本方法随坐标迁移（D1）自动成立，无需任何"排除按钮 id"的代码</b>：
     * 调用方传入的是"被删节点 + 其全部后代"的 id 集合（{@code DeleteSysMenuByIdDomainServiceImpl} 的
     * {@code collectDescendantIds}），而坐标收敛后规则行的 {@code menu_id} 只可能是页面 id
     * （D3 保存校验拒绝按钮/目录），按钮 id 再也匹配不上任何规则行，{@code findByMenuIdIn} 自然取空。
     * 页面是按钮的父节点，故删页面时集合里含页面 id → 级联清理照旧生效。
     */
    public Mono<Void> cascadeWipeByMenuIds(List<Long> menuIds) {
        if (CollectionUtils.isEmpty(menuIds)) {
            return Mono.empty();
        }
        return permissionColumnRuleRepository.findByMenuIdIn(menuIds)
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
     * <p>{@code entity_group} 空白/畸形的行（DDL D2 的 {@code DEFAULT ''} 遗留数据）跳过：
     * 值对象不接受它们（否则构造即抛错、整个级联事务回滚），而它们在运行期本就是孤儿组 = fail-open，
     * 不参与任何剔列，留着还是删掉对业务无影响，交由管理员在配置台按 V30 提示重配。
     */
    private Mono<Void> cascadeRemoveSubjects(List<Long> subjectIds, SubjectDimension dimension) {
        if (CollectionUtils.isEmpty(subjectIds)) {
            return Mono.empty();
        }
        Set<Long> removedIds = new HashSet<>(subjectIds);
        return permissionColumnRuleRepository.findAll()
                .filter(entity -> isWellFormedGroup(entity.getEntityGroup()))
                .map(PermissionColumnRuleEntity::getId)
                .collectList()
                .flatMapMany(Flux::fromIterable)
                .flatMap(id -> permissionColumnRuleDomainRepository.load(new PermissionColumnRuleId(id)))
                .collectList()
                .flatMap(domains -> {
                    List<Mono<?>> ops = new ArrayList<>();
                    List<Long> wipeIds = new ArrayList<>();
                    for (PermissionColumnRuleDomain domain : domains) {
                        PermissionColumnRuleBasicInfo info = domain.getPermissionColumnRuleBasicInfo();
                        List<Long> roleIds = new ArrayList<>(info.roleIds());
                        List<Long> deptIds = new ArrayList<>(info.deptIds());
                        List<Long> postIds = new ArrayList<>(info.postIds());
                        List<Long> userIds = new ArrayList<>(info.userIds());
                        List<Long> target = switch (dimension) {
                            case ROLE -> roleIds;
                            case DEPT -> deptIds;
                            case POST -> postIds;
                            case USER -> userIds;
                        };
                        if (target.stream().noneMatch(removedIds::contains)) {
                            continue;
                        }
                        target.removeIf(removedIds::contains);
                        if (roleIds.isEmpty() && deptIds.isEmpty() && postIds.isEmpty() && userIds.isEmpty()) {
                            // 聚合不变量：不允许无主体的规则 → 物理删除
                            wipeIds.add(domain.getPermissionColumnRuleId().value());
                        } else {
                            domain.update(new PermissionColumnRuleBasicInfo(info.menuId(), info.entityGroup(),
                                    roleIds, deptIds, postIds, userIds, info.fieldRules()));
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
     * 规则变更后失效相关缓存：列级范围解析缓存（col:scope 前缀，列权限运行时解析子域约定）、
     * 用户鉴权缓存与菜单树缓存。
     */
    private Mono<Void> invalidateGrantCaches() {
        return reactiveRedisCacheHelper.deleteCache("col:scope:*").onErrorResume(e -> Mono.empty())
                .then(reactiveRedisCacheHelper.deleteCache("user:*:menuWithPermissions").onErrorResume(e -> Mono.empty()))
                .then(reactiveRedisCacheHelper.deleteCache("user:*:menuWithoutPermissions").onErrorResume(e -> Mono.empty()))
                .then(reactiveRedisCacheHelper.deleteCache("auth:user:detail:*").onErrorResume(e -> Mono.empty()));
    }

    // ------------------------------------------------------------------ 校验

    /**
     * D3 第①条的入参前置：页面 id 不能为空（值对象同一条，但校验顺序要求先定位页面再谈组）。
     */
    private Long requirePageId(Long pageId) {
        if (pageId == null) {
            throw new PermissionColumnMenuIdNullException();
        }
        return pageId;
    }

    private static boolean isWellFormedGroup(String entityGroup) {
        try {
            PermissionColumnRuleBasicInfo.requireGroup(entityGroup);
            return true;
        } catch (RuntimeException ex) {
            return false;
        }
    }

    /**
     * 保存校验 ①②④（拒绝分支见类注释）。{@code whitelists} 为空集 = 纯删除语义，跳过 ②④。
     */
    private Mono<Void> validateScope(Long pageId, String entityGroup, List<Set<String>> whitelists) {
        if (whitelists.isEmpty()) {
            // 纯清空该 (页面,组)：仍要证明 menuId 是存活页面（否则规则行挂在按钮/目录上被"清空"是无意义操作）
            return menuScopeValidator.isPageNode(pageId)
                    .flatMap(isPageNode -> isPageNode
                            ? Mono.empty()
                            : Mono.error(new PermissionColumnMenuNotPageException()));
        }
        return menuScopeValidator.isPageNode(pageId)
                .flatMap(isPageNode -> isPageNode
                        ? Mono.empty()
                        : Mono.<Void>error(new PermissionColumnMenuNotPageException()))
                .then(entityGroupResolver.entityGroups(pageId))
                .flatMap(pageGroups -> {
                    Set<String> derivedGroups = new LinkedHashSet<>();
                    pageGroups.forEach(pageGroup -> derivedGroups.add(pageGroup.entityGroup()));
                    if (!derivedGroups.contains(entityGroup)) {
                        // V30：倒挂/未知组拒绝，并把该页合法组集合原样列进错误信息
                        return Mono.error(new PermissionColumnEntityGroupNotAllowedException(entityGroup, derivedGroups));
                    }
                    return Flux.fromIterable(whitelists)
                            .concatMap(whitelist -> fieldLockMetadata.requiredFields(pageId, entityGroup)
                                    .flatMap(required -> {
                                        Set<String> missing = new LinkedHashSet<>(required);
                                        missing.removeAll(whitelist);
                                        return missing.isEmpty()
                                                ? Mono.empty()
                                                : Mono.<Void>error(new PermissionColumnRequiredFieldMissingException(
                                                        entityGroup, missing));
                                    }))
                            .then();
                });
    }

    /**
     * 规则白名单的 key 集合（D11 比对用；结构字段不参与拒绝，见类注释第④条）。
     */
    private Set<String> whitelistKeys(PermissionColumnRuleBasicInfo basicInfo) {
        Set<String> keys = new LinkedHashSet<>();
        basicInfo.fieldRules().forEach(fieldRule -> keys.add(fieldRule.key()));
        return Collections.unmodifiableSet(keys);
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
