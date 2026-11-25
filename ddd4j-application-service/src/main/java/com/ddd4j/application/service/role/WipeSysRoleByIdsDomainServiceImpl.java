package com.ddd4j.application.service.role;

import com.ddd4j.application.service.permissionColumn.PermissionColumnRuleCommandService;
import com.ddd4j.application.service.permissionRow.PermissionRowCommandService;
import com.ddd4j.application.service.user.SysUserRoleCommandService;
import com.ddd4j.application.service.user.SysUserRoleQueryService;
import com.ddd4j.application.service.user.dto.SysUserRoleView;
import com.ddd4j.domain.auth.ReactiveSecurityUtils;
import com.ddd4j.domain.role.WipeSysRoleByIdsDomainService;
import com.ddd4j.infrastructure.persistence.r2dbc.SysRoleRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.List;

@Component
@RequiredArgsConstructor
public class WipeSysRoleByIdsDomainServiceImpl implements WipeSysRoleByIdsDomainService {

    private final SysRoleRepository sysRoleRepository;

    private final SysUserRoleQueryService sysUserRoleQueryService;

    private final SysUserRoleCommandService sysUserRoleCommandService;

    private final PermissionRowCommandService permissionRowCommandService;

    private final PermissionColumnRuleCommandService permissionColumnRuleCommandService;

    private final OwnerRoleGuard ownerRoleGuard;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Mono<Void> deleteByIds(List<Long> ids) {
        return ownerRoleGuard.guard(ids)
                .then(Flux.fromIterable(ids)
                        .flatMap(roleId -> sysUserRoleQueryService.queryLinkUserAndRoleByRoleId(roleId)
                                .flatMap(ur -> {
                                    List<Long> urIds = ur.stream().map(SysUserRoleView::getId).toList();
                                    if (CollectionUtils.isEmpty(urIds)) {
                                        return Mono.empty();
                                    }
                                    return sysUserRoleCommandService.wipe(urIds);
                                }), ReactiveSecurityUtils.concurrency()).then())
                .then(permissionRowCommandService.cascadeWipeByRoleIds(ids))
                .then(permissionColumnRuleCommandService.cascadeRemoveRoleIds(ids))
                .thenMany(sysRoleRepository.deleteAllById(ids)).then();
    }
}
