package com.ddd4j.application.service.permissionColumn;

import com.ddd4j.application.service.permissionColumn.dto.PermissionColumnRuleCommand;
import com.ddd4j.application.service.permissionColumn.dto.SaveMenuRulesCommand;
import com.ddd4j.domain.permissionColumn.DeletePermissionColumnRuleDomainService;
import com.ddd4j.domain.permissionColumn.PermissionColumnRuleBasicInfo;
import com.ddd4j.domain.permissionColumn.PermissionColumnRuleDomain;
import com.ddd4j.domain.permissionColumn.PermissionColumnRuleDomainFactory;
import com.ddd4j.domain.permissionColumn.PermissionColumnRuleDomainRepository;
import com.ddd4j.domain.permissionColumn.PermissionColumnRuleId;
import com.ddd4j.domain.permissionColumn.RestorePermissionColumnRuleDomainService;
import com.ddd4j.domain.permissionColumn.WipePermissionColumnRuleDomainService;
import com.ddd4j.domain.permissionColumn.exception.PermissionColumnMenuIdNullException;
import com.ddd4j.domain.permissionColumn.exception.PermissionColumnMenuNotButtonException;
import com.ddd4j.domain.permissionColumn.exception.PermissionColumnMenuNotFoundException;
import com.ddd4j.domain.permissionColumn.exception.PermissionColumnNotFoundException;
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
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class PermissionColumnRuleCommandService {

    /**
     * 菜单类型：1=目录，2=菜单，3=按钮。列权限规则只允许挂按钮节点。
     */
    private static final int MENU_TYPE_BUTTON = 3;

    private final PermissionColumnRuleDomainRepository permissionColumnRuleDomainRepository;

    private final PermissionColumnRuleDomainFactory permissionColumnRuleDomainFactory;

    private final DeletePermissionColumnRuleDomainService deletePermissionColumnRuleDomainService;

    private final RestorePermissionColumnRuleDomainService restorePermissionColumnRuleDomainService;

    private final WipePermissionColumnRuleDomainService wipePermissionColumnRuleDomainService;

    private final PermissionColumnRuleRepository permissionColumnRuleRepository;

    private final SysMenuRepository sysMenuRepository;

    private final ReactiveRedisCacheHelper reactiveRedisCacheHelper;

    public Mono<Long> create(PermissionColumnRuleCommand command) {
        PermissionColumnRuleBasicInfo basicInfo = new PermissionColumnRuleBasicInfo(command.getMenuId(),
                command.getRoleIds(), command.getDeptIds(), command.getPostIds(), command.getUserIds(),
                command.getFieldRules());

        PermissionColumnRuleDomain domain = permissionColumnRuleDomainFactory.newInstance(basicInfo);
        domain.create();
        return permissionColumnRuleDomainRepository.save(domain);
    }

    public Mono<Void> update(PermissionColumnRuleCommand command) {
        PermissionColumnRuleBasicInfo basicInfo = new PermissionColumnRuleBasicInfo(command.getMenuId(),
                command.getRoleIds(), command.getDeptIds(), command.getPostIds(), command.getUserIds(),
                command.getFieldRules());

        return permissionColumnRuleDomainRepository.load(new PermissionColumnRuleId(command.getId()))
                .switchIfEmpty(Mono.error(new PermissionColumnNotFoundException()))
                .flatMap(domain -> {
                    domain.update(basicInfo);
                    return permissionColumnRuleDomainRepository.save(domain);
                }).then();
    }

    /**
     * 按按钮全量保存规则集合：该按钮规则行的全量替换
     * （新增规则插入、消失规则物理删除、内容变化的更新），写路径穿领域对象。
     * 乐观锁：事务内先对菜单行 SELECT ... FOR UPDATE 串行化并发保存，
     * 再重算规则集合版本戳与入参 version 比对，不一致即抛并发冲突异常回滚。
     */
    @Transactional(rollbackFor = Exception.class)
    public Mono<Void> saveByMenu(SaveMenuRulesCommand command) {
        if (command.getMenuId() == null) {
            return Mono.error(new PermissionColumnMenuIdNullException());
        }
        List<SaveMenuRulesCommand.RuleItem> rules = command.getRules() == null ? List.of() : command.getRules();

        Set<Long> seenIds = new HashSet<>();
        for (SaveMenuRulesCommand.RuleItem rule : rules) {
            if (rule.getId() != null && !seenIds.add(rule.getId())) {
                return Mono.error(new PermissionColumnRuleDuplicateException());
            }
        }

        // 行锁必须是事务内首个语句：并发事务在此排队，先到者提交后后到者的快照才包含其写入
        return sysMenuRepository.lockByIdForUpdate(command.getMenuId())
                .switchIfEmpty(Mono.error(new PermissionColumnMenuNotFoundException()))
                .then(sysMenuRepository.findById(command.getMenuId()))
                .switchIfEmpty(Mono.error(new PermissionColumnMenuNotFoundException()))
                .flatMap(menu -> {
                    // 聚合不变量：目录(1)/页面(2) 不允许挂规则，menu_id 必须为按钮(3)
                    if (menu.getMenuType() == null || menu.getMenuType() != MENU_TYPE_BUTTON) {
                        return Mono.error(new PermissionColumnMenuNotButtonException());
                    }

                    // 先构造全部期望值：任何一条违反不变量（无主体/重复主体/非法白名单）即整体失败
                    Map<Long, PermissionColumnRuleBasicInfo> desiredById = new HashMap<>();
                    List<PermissionColumnRuleBasicInfo> desiredNew = new ArrayList<>();
                    for (SaveMenuRulesCommand.RuleItem rule : rules) {
                        PermissionColumnRuleBasicInfo basicInfo = new PermissionColumnRuleBasicInfo(
                                command.getMenuId(), rule.getRoleIds(), rule.getDeptIds(),
                                rule.getPostIds(), rule.getUserIds(), rule.getFieldRules());
                        if (rule.getId() == null) {
                            desiredNew.add(basicInfo);
                        } else {
                            desiredById.put(rule.getId(), basicInfo);
                        }
                    }

                    return permissionColumnRuleRepository.findByMenuIdAndDeleteStatus(command.getMenuId(), false)
                            .collectList()
                            .flatMap(entities -> {
                                // 乐观锁比对：版本戳不一致 = 他人已改过该按钮规则集合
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
                })
                .then(invalidateGrantCaches());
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
     * 级联清理：菜单/按钮被删除/还原/彻底删除时，物理删除引用这些菜单 ID（含后代）的全部规则
     * （软删无意义且占查询，对照行级 cascadeWipeByMenuIds）。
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
     */
    private Mono<Void> cascadeRemoveSubjects(List<Long> subjectIds, SubjectDimension dimension) {
        if (CollectionUtils.isEmpty(subjectIds)) {
            return Mono.empty();
        }
        Set<Long> removedIds = new HashSet<>(subjectIds);
        return permissionColumnRuleRepository.findAll()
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
                            domain.update(new PermissionColumnRuleBasicInfo(info.menuId(), roleIds, deptIds, postIds, userIds, info.fieldRules()));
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
