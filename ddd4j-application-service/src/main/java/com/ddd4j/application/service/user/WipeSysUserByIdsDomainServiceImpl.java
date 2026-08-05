package com.ddd4j.application.service.user;

import com.ddd4j.application.service.permissionColumn.PermissionColumnRuleCommandService;
import com.ddd4j.application.service.user.dto.SysUserRoleView;
import com.ddd4j.domain.auth.ReactiveSecurityUtils;
import com.ddd4j.domain.user.WipeSysUserByIdsDomainService;
import com.ddd4j.infrastructure.persistence.r2dbc.SysUserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.List;

@Component
@RequiredArgsConstructor
public class WipeSysUserByIdsDomainServiceImpl implements WipeSysUserByIdsDomainService {

    private final SysUserRepository sysUserRepository;

    private final SysUserRoleQueryService sysUserRoleQueryService;

    private final SysUserRoleCommandService sysUserRoleCommandService;

    private final PermissionColumnRuleCommandService permissionColumnRuleCommandService;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Mono<Void> deleteByIds(List<Long> ids) {
        return Flux.fromIterable(ids)
                .flatMap(userId -> sysUserRoleQueryService.queryLinkUserAndRole(userId)
                        .flatMap(ur -> {
                            List<Long> urIds = ur.stream().map(SysUserRoleView::getId).toList();
                            if (CollectionUtils.isEmpty(urIds)) {
                                return Mono.empty();
                            }
                            return sysUserRoleCommandService.wipe(urIds);
                        }), ReactiveSecurityUtils.concurrency())
                .then(permissionColumnRuleCommandService.cascadeRemoveUserIds(ids))
                .thenMany(sysUserRepository.deleteAllById(ids)).then();
    }
}
