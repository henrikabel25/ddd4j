package com.ddd4j.application.service.user;

import com.ddd4j.application.service.user.dto.SysUserRoleView;
import com.ddd4j.domain.role.RoleId;
import com.ddd4j.domain.user.*;
import com.ddd4j.infrastructure.cache.util.ReactiveRedisCacheHelper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;
import reactor.core.publisher.Mono;

import java.util.List;

@Component
@RequiredArgsConstructor
public class LinkUsersAndRolesDomainServiceImpl implements LinkUsersAndRolesDomainService {

    private final SysUserRoleQueryService sysUserRoleQueryService;

    private final WipeSysUserRoleByIdsDomainService wipeSysUserRoleByIdsDomainService;

    private final SysUserRoleDomainRepository sysUserRoleDomainRepository;

    private final SysUserRoleDomainFactory sysUserRoleDomainFactory;

    private final ReactiveRedisCacheHelper reactiveRedisCacheHelper;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Mono<Void> link(Long userId, List<Long> roleIds) {
        return sysUserRoleQueryService.queryLinkUserAndRole(userId).flatMap(sysUserRoleViews -> {
            List<Long> ids = sysUserRoleViews.stream().map(SysUserRoleView::getId).toList();
            Mono<Void> wiped = wipeSysUserRoleByIdsDomainService.deleteByIds(ids);

            List<Mono<Long>> saved = roleIds.stream()
                    .map(rid -> {
                        SysUserRoleDomain domain = sysUserRoleDomainFactory.newInstance(
                                new UserId(userId),
                                new RoleId(rid),
                                null
                        );
                        domain.create();
                        return sysUserRoleDomainRepository.save(domain);
                    })
                    .toList();

            return wiped.then(Mono.when(saved)).then();
        }).then(invalidateSubjectLinkCaches());
    }

    /**
     * 角色关联变更后失效相关缓存：列级/行级范围解析缓存（role 维度主体匹配）、
     * 用户鉴权缓存与菜单树缓存（登录装配的权限码/菜单随角色变化）。
     */
    private Mono<Void> invalidateSubjectLinkCaches() {
        return reactiveRedisCacheHelper.deleteCache("col:scope:*").onErrorResume(e -> Mono.empty())
                .then(reactiveRedisCacheHelper.deleteCache("row:scope:*").onErrorResume(e -> Mono.empty()))
                .then(reactiveRedisCacheHelper.deleteCache("user:*:menuWithPermissions").onErrorResume(e -> Mono.empty()))
                .then(reactiveRedisCacheHelper.deleteCache("user:*:menuWithoutPermissions").onErrorResume(e -> Mono.empty()))
                .then(reactiveRedisCacheHelper.deleteCache("auth:user:detail:*").onErrorResume(e -> Mono.empty()));
    }
}
