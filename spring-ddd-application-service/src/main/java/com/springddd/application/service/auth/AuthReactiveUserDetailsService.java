package com.springddd.application.service.auth;

import com.springddd.application.service.menu.SysMenuQueryService;
import com.springddd.application.service.menu.dto.SysMenuView;
import com.springddd.application.service.role.SysRoleQueryService;
import com.springddd.application.service.role.dto.SysRoleView;
import com.springddd.application.service.user.SysUserQueryService;
import com.springddd.application.service.user.SysUserRoleQueryService;
import com.springddd.application.service.user.dto.SysUserRoleView;
import com.springddd.domain.auth.AuthUser;
import com.springddd.domain.user.UserId;
import com.springddd.infrastructure.persistence.r2dbc.PermissionRowRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.userdetails.ReactiveUserDetailsService;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Component;
import org.springframework.util.ObjectUtils;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.List;
import java.util.stream.Collectors;

@Component
@RequiredArgsConstructor
public class AuthReactiveUserDetailsService implements ReactiveUserDetailsService {

    private final SysUserQueryService sysUserQueryService;

    private final SysUserRoleQueryService sysUserRoleQueryService;

    private final PermissionRowRepository permissionRowRepository;

    private final SysMenuQueryService sysMenuQueryService;

    private final SysRoleQueryService sysRoleQueryService;

    @Override
    public Mono<UserDetails> findByUsername(String username) {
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


}
