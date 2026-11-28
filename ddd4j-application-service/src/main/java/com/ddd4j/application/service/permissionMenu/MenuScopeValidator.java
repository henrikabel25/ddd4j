package com.ddd4j.application.service.permissionMenu;

import com.ddd4j.domain.auth.AuthUser;
import com.ddd4j.domain.auth.ReactiveSecurityUtils;
import com.ddd4j.infrastructure.persistence.entity.PermissionRowEntity;
import com.ddd4j.infrastructure.persistence.entity.SysMenuEntity;
import com.ddd4j.infrastructure.persistence.entity.SysRoleEntity;
import com.ddd4j.infrastructure.persistence.r2dbc.PermissionRowRepository;
import com.ddd4j.infrastructure.persistence.r2dbc.SysRoleRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.r2dbc.core.R2dbcEntityTemplate;
import org.springframework.data.relational.core.query.Criteria;
import org.springframework.data.relational.core.query.Query;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class MenuScopeValidator {

    private static final int MENU_TYPE_PAGE = 2;

    private static final String ADMIN_ROLE_CODE = "ADMIN";

    private final R2dbcEntityTemplate r2dbcEntityTemplate;

    private final SysRoleRepository sysRoleRepository;

    private final PermissionRowRepository permissionRowRepository;

    public Mono<Boolean> isPageNode(Long menuId) {
        if (menuId == null) {
            return Mono.just(false);
        }
        return r2dbcEntityTemplate.select(SysMenuEntity.class)
                .matching(Query.query(Criteria.where("id").is(menuId)
                        .and("menuType").is(MENU_TYPE_PAGE)
                        .and("deleteStatus").is(false)))
                .exists()
                .defaultIfEmpty(false);
    }

    public Mono<Boolean> isAuthorizedForCurrentUser(Long menuId) {
        return ReactiveSecurityUtils.getCurrentUser()
                .onErrorResume(AccessDeniedException.class, e -> Mono.empty())
                .flatMap(authUser -> isAuthorized(authUser, menuId))
                .defaultIfEmpty(false);
    }

    /** Bulk form of {@link #isAuthorizedForCurrentUser(Long)}: the subset of the given menus granted to the caller. */
    public Mono<Set<Long>> authorizedMenuIdsForCurrentUser(Collection<Long> menuIds) {
        if (menuIds == null || menuIds.isEmpty()) {
            return Mono.just(Set.of());
        }
        Set<Long> candidates = new LinkedHashSet<>(menuIds);
        return ReactiveSecurityUtils.getCurrentUser()
                .onErrorResume(AccessDeniedException.class, e -> Mono.empty())
                .flatMap(authUser -> authorizedMenuIds(authUser, candidates))
                .defaultIfEmpty(Set.of());
    }

    private Mono<Set<Long>> authorizedMenuIds(AuthUser authUser, Set<Long> menuIds) {
        List<String> roleCodes = authUser.getRoles();
        if (roleCodes != null && roleCodes.contains(ADMIN_ROLE_CODE)) {
            return Mono.just(menuIds);
        }
        if (roleCodes == null || roleCodes.isEmpty()) {
            return Mono.just(Set.of());
        }
        return Flux.fromIterable(roleCodes)
                .flatMap(sysRoleRepository::findByRoleCodeAndDeleteStatusFalse)
                .map(SysRoleEntity::getId)
                .distinct()
                .collectList()
                .flatMap(roleIds -> roleIds.isEmpty()
                        ? Mono.just(Set.<Long>of())
                        : permissionRowRepository.findByRoleIdInAndDeleteStatus(roleIds, false)
                                .map(PermissionRowEntity::getMenuId)
                                .filter(menuIds::contains)
                                .collect(Collectors.<Long>toSet()));
    }

    public Mono<Boolean> validate(Long menuId) {
        return isPageNode(menuId)
                .flatMap(pageNode -> pageNode
                        ? isAuthorizedForCurrentUser(menuId)
                        : Mono.just(false))
                .defaultIfEmpty(false)
                .doOnNext(valid -> {
                    if (valid) {
                        return;
                    }
                    if (menuId == null) {
                        log.debug("菜单归属校验未通过：menuId 缺失（该接口未登记在 sys_menu 按钮上，或归属不唯一）");
                    } else {
                        log.warn("菜单归属校验未通过：menuId={} 不是存活页面节点（menu_type≠2）或当前用户在其上无 permission_row 授权行",
                                menuId);
                    }
                });
    }

    private Mono<Boolean> isAuthorized(AuthUser authUser, Long menuId) {
        List<String> roleCodes = authUser.getRoles();
        if (roleCodes != null && roleCodes.contains(ADMIN_ROLE_CODE)) {
            return Mono.just(true);
        }
        if (menuId == null || roleCodes == null || roleCodes.isEmpty()) {
            return Mono.just(false);
        }
        return Flux.fromIterable(roleCodes)
                .flatMap(sysRoleRepository::findByRoleCodeAndDeleteStatusFalse)
                .collectList()
                .flatMap(roles -> {
                    if (roles.isEmpty()) {
                        return Mono.just(false);
                    }
                    List<Long> roleIds = roles.stream().map(SysRoleEntity::getId).toList();
                    return permissionRowRepository
                            .findByRoleIdInAndMenuIdAndDeleteStatus(roleIds, menuId, false)
                            .hasElements()
                            .defaultIfEmpty(false);
                });
    }
}
