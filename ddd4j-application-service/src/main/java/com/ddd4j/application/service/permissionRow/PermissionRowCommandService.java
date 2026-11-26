package com.ddd4j.application.service.permissionRow;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ddd4j.application.service.permissionColumn.ScannedClass;
import com.ddd4j.application.service.permissionColumn.ScanBaseline;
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
import com.ddd4j.domain.permissionRow.exception.PermissionRowScopeDuplicateException;
import com.ddd4j.domain.permissionRow.exception.PermissionRowScopeNotAllowedException;
import com.ddd4j.domain.permissionRow.exception.PermissionRowVersionConflictException;
import com.ddd4j.domain.permissionRow.exception.PermissionScopeTargetClassInvalidException;
import com.ddd4j.infrastructure.cache.util.ReactiveRedisCacheHelper;
import com.ddd4j.infrastructure.persistence.entity.PermissionRowEntity;
import com.ddd4j.infrastructure.persistence.entity.PermissionScopeEntity;
import com.ddd4j.infrastructure.persistence.entity.SysMenuEntity;
import com.ddd4j.infrastructure.persistence.r2dbc.PermissionRowRepository;
import com.ddd4j.infrastructure.persistence.r2dbc.PermissionScopeRepository;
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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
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

    private final PermissionScopeRepository permissionScopeRepository;

    private final SysMenuRepository sysMenuRepository;

    private final SysRoleRepository sysRoleRepository;

    private final ReactiveRedisCacheHelper reactiveRedisCacheHelper;

    private final OwnerRoleChecker ownerRoleChecker;

    private final ScanBaseline scanBaseline;

    private final ObjectMapper objectMapper;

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
     * 按角色全量保存两件事：{@code grants} = "能不能进"（{@code permission_row}，坐标是菜单，
     * 新增行插入、消失行物理删除），{@code scopes} = "能看哪些行"（{@code permission_scope}，
     * 坐标是数据类，逐类覆盖、未提交的软删）。授权行的四个范围列本期起停写（列留着，等迁移脚本搬）。
     * 乐观锁：事务内先对角色行 SELECT ... FOR UPDATE 串行化并发保存，
     * 再重算两张表的集合版本戳与入参 version 比对，不一致即抛并发冲突异常回滚。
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

        // 范围坐标先验后写：类名不在清单里 / 是写侧 Command 类 → 运行期永远匹配不上，直接 1977 挡住
        Map<String, SaveRoleGrantsCommand.ScopeItem> desiredScopes = new LinkedHashMap<>();
        for (SaveRoleGrantsCommand.ScopeItem scope : command.getScopes() == null
                ? List.<SaveRoleGrantsCommand.ScopeItem>of() : command.getScopes()) {
            String targetClass = scope.getTargetClass() == null ? "" : scope.getTargetClass().trim();
            ScannedClass scanned = targetClass.isEmpty() ? null : scanBaseline.scanned(targetClass).orElse(null);
            if (scanned == null || scanned.source() != ScannedClass.Source.VIEW) {
                return Mono.error(new PermissionScopeTargetClassInvalidException(targetClass));
            }
            if (desiredScopes.put(targetClass, scope) != null
                    || hasDuplicateId(scope.getDeptIds()) || hasDuplicateId(scope.getDeptTreeIds())
                    || hasDuplicateId(scope.getPostIds()) || hasDuplicateId(scope.getUserIds())
                    || hasDuplicateId(scope.getRoleIds())) {
                return Mono.error(new PermissionRowScopeDuplicateException());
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

                    return Mono.zip(permissionRowRepository.findByRoleIdAndDeleteStatus(command.getRoleId(), false)
                                    .collectList(),
                            permissionScopeRepository.findByRoleIdInAndDeleteStatus(List.of(command.getRoleId()), false)
                                    .collectList())
                            .flatMap(tuple -> {
                                // 乐观锁比对：戳跨 permission_row + permission_scope 两张表
                                if (!GrantVersionStamp.of(tuple.getT1(), tuple.getT2()).equals(command.getVersion())) {
                                    return Mono.<Void>error(new PermissionRowVersionConflictException());
                                }
                                return Flux.fromIterable(tuple.getT1())
                                        .flatMap(e -> permissionRowDomainRepository.load(new PermissionRowId(e.getId())))
                                        .collectList()
                                        .flatMap(existing -> {
                                            List<Mono<?>> ops = new ArrayList<>(
                                                    replaceGrants(command.getRoleId(), desired, existing));
                                            ops.addAll(replaceScopes(command.getRoleId(), desiredScopes, tuple.getT2()));
                                            return Flux.concat(ops).then();
                                        });
                            });
                })
                .then(invalidateGrantCaches());
    }

    /**
     * 授权行（"能不能进"）的整组替换：新增行插入、消失行物理删除（软删会占用 uk_role_menu 唯一键）。
     * <p>已有行不写：菜单行的可变内容只剩四个范围列，而范围列本期起停写（列不删，老值由迁移脚本搬走），
     * 覆盖它等于把迁移前那几处配置洗成 null。
     */
    private List<Mono<?>> replaceGrants(Long roleId, Map<Long, PermissionRowBasicInfo> desired,
                                        List<PermissionRowDomain> existing) {
        Map<Long, PermissionRowDomain> existingByMenu = new HashMap<>();
        for (PermissionRowDomain domain : existing) {
            existingByMenu.put(domain.getPermissionRowBasicInfo().menuId(), domain);
        }
        List<Mono<?>> ops = new ArrayList<>();
        for (Map.Entry<Long, PermissionRowBasicInfo> entry : desired.entrySet()) {
            if (existingByMenu.containsKey(entry.getKey())) {
                continue;
            }
            PermissionRowDomain domain = permissionRowDomainFactory.newInstance(entry.getValue());
            domain.create();
            ops.add(permissionRowDomainRepository.save(domain));
        }
        List<Long> revokedIds = existing.stream()
                .filter(d -> !desired.containsKey(d.getPermissionRowBasicInfo().menuId()))
                .map(d -> d.getPermissionRowId().value())
                .toList();
        if (!revokedIds.isEmpty()) {
            ops.add(wipePermissionRowDomainService.wipeByIds(revokedIds));
        }
        return ops;
    }

    /**
     * 行范围（"能看哪些行"）的整组替换：坐标 (角色, 数据类)，本次提交的逐类新增或覆盖，
     * 库里存在但本次没提交的软删（{@code delete_status=1}，本表无唯一键，不必物理删）。
     * <p>四列全空的行 = 该数据类全部可见，是有效配置而不是"没配"，所以删除维度要留一行空范围。
     * 与库内完全一致的类不落 save：否则每次保存都会把版本戳推高，把"他人改过"与"我没改"混成一谈。
     */
    private List<Mono<?>> replaceScopes(Long roleId, Map<String, SaveRoleGrantsCommand.ScopeItem> desired,
                                        List<PermissionScopeEntity> existing) {
        Map<String, PermissionScopeEntity> existingByClass = new HashMap<>();
        for (PermissionScopeEntity entity : existing) {
            existingByClass.put(entity.getTargetClass(), entity);
        }

        List<Mono<?>> ops = new ArrayList<>();
        for (Map.Entry<String, SaveRoleGrantsCommand.ScopeItem> entry : desired.entrySet()) {
            PermissionScopeEntity entity = existingByClass.get(entry.getKey());
            boolean created = entity == null;
            if (created) {
                entity = new PermissionScopeEntity();
                entity.setRoleId(roleId);
                entity.setTargetClass(entry.getKey());
                entity.setDeleteStatus(false);
            }
            SaveRoleGrantsCommand.ScopeItem item = entry.getValue();
            String deptIds = writeIds(item.getDeptIds());
            String deptTreeIds = writeIds(item.getDeptTreeIds());
            String postIds = writeIds(item.getPostIds());
            String userIds = writeIds(item.getUserIds());
            String roleIds = writeIds(item.getRoleIds());
            if (!created && Objects.equals(entity.getDeptIds(), deptIds)
                    && Objects.equals(entity.getDeptTreeIds(), deptTreeIds)
                    && Objects.equals(entity.getPostIds(), postIds)
                    && Objects.equals(entity.getUserIds(), userIds)
                    && Objects.equals(entity.getRoleIds(), roleIds)) {
                continue;
            }
            entity.setDeptIds(deptIds);
            entity.setDeptTreeIds(deptTreeIds);
            entity.setPostIds(postIds);
            entity.setUserIds(userIds);
            entity.setRoleIds(roleIds);
            ops.add(permissionScopeRepository.save(entity));
        }

        for (PermissionScopeEntity entity : existing) {
            if (!desired.containsKey(entity.getTargetClass())) {
                entity.setDeleteStatus(true);
                ops.add(permissionScopeRepository.save(entity));
            }
        }
        return ops;
    }

    private boolean hasDuplicateId(List<Long> ids) {
        return ids != null && new HashSet<>(ids).size() != ids.size();
    }

    /**
     * 维度列表 → JSON 数组字符串，口径与 {@code PermissionRowDomainRepositoryImpl} 一致：
     * 空列表写 null（"该维度不参与"），由 {@code RowScopeResolver.parseIds} 读回。
     */
    private String writeIds(List<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return null;
        }
        try {
            return objectMapper.writeValueAsString(ids);
        } catch (JsonProcessingException ex) {
            throw new RuntimeException("Failed to write permission scope config", ex);
        }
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
