package com.ddd4j.application.service.permissionRow;

import com.ddd4j.application.service.permissionRow.dto.PermissionRowCommand;
import com.ddd4j.application.service.permissionRow.dto.SaveRoleGrantsCommand;
import com.ddd4j.application.service.role.OwnerRoleChecker;
import com.ddd4j.domain.auth.ReactiveSecurityUtils;
import com.ddd4j.domain.permissionRow.DeletePermissionRowDomainService;
import com.ddd4j.domain.permissionRow.PermissionRowBasicInfo;
import com.ddd4j.domain.permissionRow.PermissionRowDomain;
import com.ddd4j.domain.permissionRow.PermissionRowDomainFactory;
import com.ddd4j.domain.permissionRow.PermissionRowDomainRepository;
import com.ddd4j.domain.permissionRow.PermissionRowId;
import com.ddd4j.domain.permissionRow.RestorePermissionRowDomainService;
import com.ddd4j.domain.permissionRow.WipePermissionRowDomainService;
import com.ddd4j.domain.permissionRow.exception.PermissionRowMenuDuplicateException;
import com.ddd4j.domain.permissionRow.exception.PermissionRowNotFoundException;
import com.ddd4j.domain.permissionRow.exception.PermissionRowRoleIdNullException;
import com.ddd4j.domain.permissionRow.exception.PermissionRowScopeNotAllowedException;
import com.ddd4j.domain.permissionRow.exception.PermissionRowVersionConflictException;
import com.ddd4j.infrastructure.cache.util.ReactiveRedisCacheHelper;
import com.ddd4j.infrastructure.persistence.entity.PermissionRowEntity;
import com.ddd4j.infrastructure.persistence.entity.SysMenuEntity;
import com.ddd4j.infrastructure.persistence.r2dbc.PermissionRowRepository;
import com.ddd4j.infrastructure.persistence.r2dbc.SysMenuRepository;
import com.ddd4j.infrastructure.persistence.r2dbc.SysRoleRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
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
public class PermissionRowCommandService {

    /**
     * 菜单类型：1=目录，2=菜单，3=按钮。仅菜单（2）允许配置行级数据范围。
     */
    private static final int MENU_TYPE_MENU = 2;

    private final PermissionRowDomainRepository permissionRowDomainRepository;

    private final PermissionRowDomainFactory permissionRowDomainFactory;

    private final DeletePermissionRowDomainService deletePermissionRowDomainService;

    private final RestorePermissionRowDomainService restorePermissionRowDomainService;

    private final WipePermissionRowDomainService wipePermissionRowDomainService;

    private final PermissionRowRepository permissionRowRepository;

    private final SysMenuRepository sysMenuRepository;

    private final SysRoleRepository sysRoleRepository;

    private final ReactiveRedisCacheHelper reactiveRedisCacheHelper;

    private final OwnerRoleChecker ownerRoleChecker;

    public Mono<Long> create(PermissionRowCommand command) {
        PermissionRowBasicInfo permissionRowBasicInfo = new PermissionRowBasicInfo(command.getRoleId(), command.getMenuId(), command.getDeptIds(), command.getDeptTreeIds(), command.getPostIds(), command.getUserIds());

        PermissionRowDomain domain = permissionRowDomainFactory.newInstance(permissionRowBasicInfo);
        domain.create();
        return permissionRowDomainRepository.save(domain);
    }

    public Mono<Void> update(PermissionRowCommand command) {
        PermissionRowBasicInfo permissionRowBasicInfo = new PermissionRowBasicInfo(command.getRoleId(), command.getMenuId(), command.getDeptIds(), command.getDeptTreeIds(), command.getPostIds(), command.getUserIds());

        return permissionRowDomainRepository.load(new PermissionRowId(command.getId()))
                .switchIfEmpty(Mono.error(new PermissionRowNotFoundException()))
                .flatMap(domain -> {
                    domain.update(permissionRowBasicInfo);
                    return permissionRowDomainRepository.save(domain);
                }).then();
    }

    /**
     * 按角色全量保存授权集合：该角色授权行的全量替换
     * （新增行插入、消失行物理删除、范围列变化的更新），写路径穿领域对象。
     * 乐观锁：事务内先对角色行 SELECT ... FOR UPDATE 串行化并发保存，
     * 再重算授权集合版本戳与入参 version 比对，不一致即抛并发冲突异常回滚。
     */
    @Transactional(rollbackFor = Exception.class)
    public Mono<Void> saveByRole(SaveRoleGrantsCommand command) {
        if (command.getRoleId() == null) {
            return Mono.error(new PermissionRowRoleIdNullException());
        }

        // D21①行权限上界：只有 owner 才能授予行权限（授予他人访问权是特权操作）
        return ReactiveSecurityUtils.getCurrentUserId()
                .flatMap(ownerRoleChecker::hasOwnerRole)
                .flatMap(isOwner -> {
                    if (!Boolean.TRUE.equals(isOwner)) {
                        return Mono.error(new AccessDeniedException("Only owner roles can grant row permissions"));
                    }
                    return doSaveByRole(command);
                });
    }

    private Mono<Void> doSaveByRole(SaveRoleGrantsCommand command) {
        List<SaveRoleGrantsCommand.GrantItem> grants = command.getGrants() == null ? List.of() : command.getGrants();

        Set<Long> seen = new HashSet<>();
        for (SaveRoleGrantsCommand.GrantItem grant : grants) {
            if (!seen.add(grant.getMenuId())) {
                return Mono.error(new PermissionRowMenuDuplicateException());
            }
        }

        List<Long> menuIds = grants.stream().map(SaveRoleGrantsCommand.GrantItem::getMenuId).toList();

        // 行锁必须是事务内首个语句：并发事务在此排队，先到者提交后后到者的快照才包含其写入
        return sysRoleRepository.lockByIdForUpdate(command.getRoleId())
                .thenMany(sysMenuRepository.findByIdInAndDeleteStatus(menuIds, false))
                .collectMap(SysMenuEntity::getId, SysMenuEntity::getMenuType)
                .flatMap(typeMap -> {
                    // 聚合不变量：目录(1)/按钮(3) 的授权行四个范围列必须为空
                    Map<Long, PermissionRowBasicInfo> desired = new HashMap<>();
                    for (SaveRoleGrantsCommand.GrantItem grant : grants) {
                        PermissionRowBasicInfo basicInfo = new PermissionRowBasicInfo(
                                command.getRoleId(), grant.getMenuId(),
                                grant.getDeptIds(), grant.getDeptTreeIds(), grant.getPostIds(), grant.getUserIds());
                        Integer menuType = typeMap.get(grant.getMenuId());
                        if (menuType != null && menuType != MENU_TYPE_MENU && !basicInfo.isScopeEmpty()) {
                            return Mono.error(new PermissionRowScopeNotAllowedException());
                        }
                        desired.put(grant.getMenuId(), basicInfo);
                    }

                    return permissionRowRepository.findByRoleIdAndDeleteStatus(command.getRoleId(), false)
                            .collectList()
                            .flatMap(entities -> {
                                // 乐观锁比对：版本戳不一致 = 他人已改过该角色授权集合
                                if (!GrantVersionStamp.of(entities).equals(command.getVersion())) {
                                    return Mono.<Void>error(new PermissionRowVersionConflictException());
                                }
                                return Flux.fromIterable(entities)
                                        .flatMap(e -> permissionRowDomainRepository.load(new PermissionRowId(e.getId())))
                                        .collectList()
                                        .flatMap(existing -> {
                                            Map<Long, PermissionRowDomain> existingByMenu = new HashMap<>();
                                            for (PermissionRowDomain domain : existing) {
                                                existingByMenu.put(domain.getPermissionRowBasicInfo().menuId(), domain);
                                            }

                                            List<Mono<?>> ops = new ArrayList<>();

                                            // 新增 / 更新
                                            for (Map.Entry<Long, PermissionRowBasicInfo> entry : desired.entrySet()) {
                                                PermissionRowDomain current = existingByMenu.get(entry.getKey());
                                                if (current == null) {
                                                    PermissionRowDomain domain = permissionRowDomainFactory.newInstance(entry.getValue());
                                                    domain.create();
                                                    ops.add(permissionRowDomainRepository.save(domain));
                                                } else if (!entry.getValue().equals(current.getPermissionRowBasicInfo())) {
                                                    current.update(entry.getValue());
                                                    ops.add(permissionRowDomainRepository.save(current));
                                                }
                                            }

                                            // 消失的行 = 撤销授权，物理删除（软删会占用 uk_role_menu 唯一键）
                                            List<Long> revokedIds = existing.stream()
                                                    .filter(d -> !desired.containsKey(d.getPermissionRowBasicInfo().menuId()))
                                                    .map(d -> d.getPermissionRowId().value())
                                                    .toList();
                                            if (!revokedIds.isEmpty()) {
                                                ops.add(wipePermissionRowDomainService.wipeByIds(revokedIds));
                                            }

                                            return Flux.concat(ops).then();
                                        });
                            });
                })
                .then(invalidateGrantCaches());
    }

    /**
     * 授权级联清理：角色被软删时，同步软删该角色全部授权行（含范围配置），并失效相关缓存。
     */
    public Mono<Void> cascadeDeleteByRoleIds(List<Long> roleIds) {
        if (CollectionUtils.isEmpty(roleIds)) {
            return Mono.empty();
        }
        return permissionRowRepository.findByRoleIdInAndDeleteStatus(roleIds, false)
                .map(PermissionRowEntity::getId)
                .collectList()
                .flatMap(ids -> ids.isEmpty() ? Mono.empty() : deletePermissionRowDomainService.deleteByIds(ids))
                .then(invalidateGrantCaches());
    }

    /**
     * 授权级联清理：角色被还原时，同步还原该角色已软删的授权行，并失效相关缓存。
     */
    public Mono<Void> cascadeRestoreByRoleIds(List<Long> roleIds) {
        if (CollectionUtils.isEmpty(roleIds)) {
            return Mono.empty();
        }
        return permissionRowRepository.findByRoleIdInAndDeleteStatus(roleIds, true)
                .map(PermissionRowEntity::getId)
                .collectList()
                .flatMap(ids -> ids.isEmpty() ? Mono.empty() : restorePermissionRowDomainService.restoreByIds(ids))
                .then(invalidateGrantCaches());
    }

    /**
     * 授权级联清理：角色被彻底删除时，同步物理删除该角色全部授权行（无论软删状态），并失效相关缓存。
     */
    public Mono<Void> cascadeWipeByRoleIds(List<Long> roleIds) {
        if (CollectionUtils.isEmpty(roleIds)) {
            return Mono.empty();
        }
        return permissionRowRepository.findByRoleIdIn(roleIds)
                .map(PermissionRowEntity::getId)
                .collectList()
                .flatMap(ids -> ids.isEmpty() ? Mono.empty() : wipePermissionRowDomainService.wipeByIds(ids))
                .then(invalidateGrantCaches());
    }

    /**
     * 授权级联清理：菜单/按钮被软删时，同步软删引用这些菜单 ID（含后代）的授权行，并失效相关缓存。
     */
    public Mono<Void> cascadeDeleteByMenuIds(List<Long> menuIds) {
        if (CollectionUtils.isEmpty(menuIds)) {
            return Mono.empty();
        }
        return permissionRowRepository.findByMenuIdInAndDeleteStatus(menuIds, false)
                .map(PermissionRowEntity::getId)
                .collectList()
                .flatMap(ids -> ids.isEmpty() ? Mono.empty() : deletePermissionRowDomainService.deleteByIds(ids))
                .then(invalidateGrantCaches());
    }

    /**
     * 授权级联清理：菜单/按钮被还原时，同步还原引用这些菜单 ID（含后代）的已软删授权行，并失效相关缓存。
     */
    public Mono<Void> cascadeRestoreByMenuIds(List<Long> menuIds) {
        if (CollectionUtils.isEmpty(menuIds)) {
            return Mono.empty();
        }
        return permissionRowRepository.findByMenuIdInAndDeleteStatus(menuIds, true)
                .map(PermissionRowEntity::getId)
                .collectList()
                .flatMap(ids -> ids.isEmpty() ? Mono.empty() : restorePermissionRowDomainService.restoreByIds(ids))
                .then(invalidateGrantCaches());
    }

    /**
     * 授权级联清理：菜单/按钮被彻底删除时，同步物理删除引用这些菜单 ID（含后代）的授权行（无论软删状态），并失效相关缓存。
     */
    public Mono<Void> cascadeWipeByMenuIds(List<Long> menuIds) {
        if (CollectionUtils.isEmpty(menuIds)) {
            return Mono.empty();
        }
        return permissionRowRepository.findByMenuIdIn(menuIds)
                .map(PermissionRowEntity::getId)
                .collectList()
                .flatMap(ids -> ids.isEmpty() ? Mono.empty() : wipePermissionRowDomainService.wipeByIds(ids))
                .then(invalidateGrantCaches());
    }

    /**
     * 授权变更后失效相关缓存：行级范围解析缓存（row:scope 前缀，row-scope 子域约定）、
     * 用户鉴权缓存与菜单树缓存（登录装配数据源为本表）。
     */
    private Mono<Void> invalidateGrantCaches() {
        return reactiveRedisCacheHelper.deleteCache("row:scope:*").onErrorResume(e -> Mono.empty())
                .then(reactiveRedisCacheHelper.deleteCache("user:*:menuWithPermissions").onErrorResume(e -> Mono.empty()))
                .then(reactiveRedisCacheHelper.deleteCache("user:*:menuWithoutPermissions").onErrorResume(e -> Mono.empty()))
                .then(reactiveRedisCacheHelper.deleteCache("auth:user:detail:*").onErrorResume(e -> Mono.empty()));
    }

    public Mono<Void> delete(List<Long> ids) {
        return deletePermissionRowDomainService.deleteByIds(ids);
    }

    public Mono<Void> restore(List<Long> ids) {
        return restorePermissionRowDomainService.restoreByIds(ids);
    }

    public Mono<Void> wipe(List<Long> ids) {
        return wipePermissionRowDomainService.wipeByIds(ids);
    }
}
