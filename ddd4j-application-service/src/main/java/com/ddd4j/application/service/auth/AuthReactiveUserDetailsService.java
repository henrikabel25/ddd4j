package com.ddd4j.application.service.auth;

import com.ddd4j.application.service.common.WriteLookupQuerySupport;
import com.ddd4j.application.service.menu.SysMenuQueryService;
import com.ddd4j.application.service.menu.dto.SysMenuView;
import com.ddd4j.application.service.role.SysRoleQueryService;
import com.ddd4j.application.service.role.dto.SysRoleView;
import com.ddd4j.application.service.user.SysUserQueryService;
import com.ddd4j.application.service.user.SysUserRoleQueryService;
import com.ddd4j.application.service.user.dto.SysUserRoleView;
import com.ddd4j.domain.auth.AuthUser;
import com.ddd4j.domain.datasource.DataSourceRoute;
import com.ddd4j.domain.menu.SysMenuDomain;
import com.ddd4j.domain.menu.SysMenuDomainRepository;
import com.ddd4j.domain.permissionRow.PermissionRowDomain;
import com.ddd4j.domain.permissionRow.PermissionRowDomainRepository;
import com.ddd4j.domain.role.SysRoleDomain;
import com.ddd4j.domain.role.SysRoleDomainRepository;
import com.ddd4j.domain.user.SysUserDomain;
import com.ddd4j.domain.user.SysUserDomainRepository;
import com.ddd4j.domain.user.SysUserRoleDomain;
import com.ddd4j.domain.user.SysUserRoleDomainRepository;
import com.ddd4j.domain.user.UserId;
import com.ddd4j.infrastructure.persistence.r2dbc.PermissionRowRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.core.userdetails.ReactiveUserDetailsService;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Component;
import org.springframework.util.ObjectUtils;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Component
@RequiredArgsConstructor
public class AuthReactiveUserDetailsService implements ReactiveUserDetailsService {

    private final SysUserQueryService sysUserQueryService;

    private final SysUserRoleQueryService sysUserRoleQueryService;

    private final PermissionRowRepository permissionRowRepository;

    private final SysMenuQueryService sysMenuQueryService;

    private final SysRoleQueryService sysRoleQueryService;

    @Autowired(required = false)
    private SysUserDomainRepository sysUserDomainRepository;

    @Autowired(required = false)
    private SysUserRoleDomainRepository sysUserRoleDomainRepository;

    @Autowired(required = false)
    private SysRoleDomainRepository sysRoleDomainRepository;

    @Autowired(required = false)
    private PermissionRowDomainRepository permissionRowDomainRepository;

    @Autowired(required = false)
    private SysMenuDomainRepository sysMenuDomainRepository;

    @Autowired(required = false)
    private WriteLookupQuerySupport writeLookupQuerySupport;

    @Override
    public Mono<UserDetails> findByUsername(String username) {
        return Mono.deferContextual(context -> DataSourceRoute.isWrite(context)
                ? findByUsernameFromEvents(username)
                : findByUsernameFromRead(username));
    }

    private Mono<UserDetails> findByUsernameFromRead(String username) {
        return sysUserQueryService.queryUserByUsername(username)
                .flatMap(sysUserView -> {
                    AuthUser user = new AuthUser();
                    user.setUserId(new UserId(sysUserView.getId()));
                    user.setUsername(sysUserView.getUsername());
                    user.setPassword(sysUserView.getPassword());
                    user.setLockStatus(sysUserView.getLockStatus());

                    return sysUserRoleQueryService.queryLinkUserAndRole(user.getUserId().value())
                            .flatMapMany(Flux::fromIterable)
                            .map(SysUserRoleView::getRoleId)
                            .distinct()
                            .collectList()
                            .flatMap(roleIds -> {
                                return Flux.fromIterable(roleIds)
                                        .flatMap(sysRoleQueryService::getById)
                                        .collectList()
                                        .flatMap(roleViews -> {
                                            List<String> roles = roleViews.stream()
                                                    .map(SysRoleView::getRoleCode)
                                                    .toList();
                                            user.setRoles(roles);

                                            // 授权事实源已切换为 permission_row（行存在 = 授权），多角色取 menuId 并集
                                            return permissionRowRepository.findByRoleIdInAndDeleteStatus(roleIds, false)
                                                    .flatMap(permissionRow ->
                                                            sysMenuQueryService.queryByMenuId(permissionRow.getMenuId())
                                                                    .switchIfEmpty(Mono.empty())
                                                    )
                                                    .collectList()
                                                    .map(menus -> {
                                                        user.setMenuIds(menus.stream().map(SysMenuView::getId).toList());

                                                        List<String> permissions = menus.stream()
                                                                .map(SysMenuView::getPermission)
                                                                .filter(permission -> !ObjectUtils.isEmpty(permission))
                                                                .distinct()
                                                                .collect(Collectors.toList());

                                                        user.setPermissions(permissions);
                                                        return user;
                                                    });

                                        });
                            });

                });
    }

    private Mono<UserDetails> findByUsernameFromEvents(String username) {
        if (sysUserDomainRepository == null || sysUserRoleDomainRepository == null
                || sysRoleDomainRepository == null || permissionRowDomainRepository == null
                || sysMenuDomainRepository == null || writeLookupQuerySupport == null) {
            return Mono.error(new IllegalStateException("Auth event repositories are unavailable"));
        }
        return writeLookupQuerySupport.usersByUsername(username)
                .flatMap(users -> {
                    SysUserDomain user = users.stream()
                            .filter(candidate -> !Boolean.TRUE.equals(candidate.getDeleteStatus()))
                            .filter(candidate -> candidate.getAccount() != null
                                    && candidate.getAccount().getUsername() != null
                                    && username != null
                                    && username.equals(candidate.getAccount().getUsername().value()))
                            .findFirst()
                            .orElse(null);
                    if (user == null) {
                        return Mono.empty();
                    }
                    AuthUser authUser = new AuthUser();
                    authUser.setUserId(user.getUserId());
                    authUser.setUsername(user.getAccount().getUsername().value());
                    authUser.setPassword(user.getAccount().getPassword() == null
                            ? null : user.getAccount().getPassword().value());
                    authUser.setLockStatus(user.getAccount().getLockStatus());
                    Long userId = user.getUserId() == null ? null : user.getUserId().value();
                    return writeLookupQuerySupport.userRolesByUser(userId)
                            .flatMap(links -> {
                                List<Long> linkedRoleIds = links.stream()
                                        .filter(link -> !Boolean.TRUE.equals(link.getDeleteStatus()))
                                        .filter(link -> link.getUserId() != null && userId != null
                                                && userId.equals(link.getUserId().value()))
                                        .filter(link -> link.getRoleId() != null
                                                && link.getRoleId().value() != null)
                                        .map(link -> link.getRoleId().value())
                                        .distinct()
                                        .toList();
                                return writeLookupQuerySupport.rolesByIds(linkedRoleIds)
                                        .flatMap(roleDomains -> writeLookupQuerySupport
                                                .permissionRowsByRoles(linkedRoleIds)
                                                .flatMap(rowDomains -> {
                                                    List<Long> menuIds = rowDomains.stream()
                                                            .filter(row -> !Boolean.TRUE.equals(row.getDeleteStatus()))
                                                            .filter(row -> row.getPermissionRowBasicInfo() != null)
                                                            .map(row -> row.getPermissionRowBasicInfo().menuId())
                                                            .filter(java.util.Objects::nonNull)
                                                            .distinct()
                                                            .toList();
                                                    return writeLookupQuerySupport.menusByIds(menuIds)
                                                            .map(menuDomains -> buildAuthUser(authUser, user, links,
                                                                    roleDomains, rowDomains, menuDomains));
                                                }));
                            });
                });
    }

    private AuthUser buildAuthUser(AuthUser authUser, SysUserDomain user, List<SysUserRoleDomain> links,
                                   List<SysRoleDomain> roleDomains, List<PermissionRowDomain> rowDomains,
                                   List<SysMenuDomain> menuDomains) {
        Long userId = user.getUserId() == null ? null : user.getUserId().value();
        List<Long> linkedRoleIds = links.stream()
                .filter(link -> !Boolean.TRUE.equals(link.getDeleteStatus()))
                .filter(link -> link.getUserId() != null && link.getUserId().value() != null
                        && link.getUserId().value().equals(userId))
                .filter(link -> link.getRoleId() != null && link.getRoleId().value() != null)
                .map(link -> link.getRoleId().value())
                .distinct()
                .toList();
        Map<Long, SysRoleDomain> roleById = new LinkedHashMap<>();
        for (SysRoleDomain role : roleDomains) {
            if (!Boolean.TRUE.equals(role.getDeleteStatus())
                    && role.getRoleId() != null && role.getRoleId().value() != null) {
                roleById.put(role.getRoleId().value(), role);
            }
        }
        List<SysRoleDomain> roles = linkedRoleIds.stream()
                .map(roleById::get)
                .filter(java.util.Objects::nonNull)
                .toList();
        List<String> roleCodes = roles.stream()
                .map(role -> role.getRoleBasicInfo() == null ? null : role.getRoleBasicInfo().roleCode())
                .collect(Collectors.toList());
        authUser.setRoles(roleCodes);

        Set<Long> roleIdSet = new LinkedHashSet<>(linkedRoleIds);
        Map<Long, SysMenuDomain> menuById = new LinkedHashMap<>();
        for (SysMenuDomain menu : menuDomains) {
            if (!Boolean.TRUE.equals(menu.getDeleteStatus())
                    && menu.getMenuId() != null && menu.getMenuId().value() != null) {
                menuById.put(menu.getMenuId().value(), menu);
            }
        }
        List<Long> menuIds = new ArrayList<>();
        Set<Long> seenMenuIds = new LinkedHashSet<>();
        for (PermissionRowDomain row : rowDomains) {
            if (Boolean.TRUE.equals(row.getDeleteStatus()) || row.getPermissionRowBasicInfo() == null) {
                continue;
            }
            Long roleId = row.getPermissionRowBasicInfo().roleId();
            Long menuId = row.getPermissionRowBasicInfo().menuId();
            if (roleId == null || menuId == null || !roleIdSet.contains(roleId)) {
                continue;
            }
            if (menuById.containsKey(menuId)) {
                menuIds.add(menuId);
            }
        }
        // Preserve the read-side list semantics (duplicate grants yield duplicate ids).
        authUser.setMenuIds(menuIds);
        List<String> permissions = menuIds.stream()
                .map(menuById::get)
                .map(menu -> menu == null || menu.getButton() == null ? null : menu.getButton().permission())
                .filter(permission -> !ObjectUtils.isEmpty(permission))
                .distinct()
                .collect(Collectors.toList());
        authUser.setPermissions(permissions);
        return authUser;
    }


}
