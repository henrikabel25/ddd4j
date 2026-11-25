package com.ddd4j.application.service.role;

import com.ddd4j.application.service.permissionColumn.PermissionColumnRuleCommandService;
import com.ddd4j.application.service.permissionRow.PermissionRowCommandService;
import com.ddd4j.domain.auth.ReactiveSecurityUtils;
import com.ddd4j.domain.role.DeleteSysRoleByIdDomainService;
import com.ddd4j.domain.role.RoleId;
import com.ddd4j.domain.role.SysRoleDomainRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.List;

@Component
@RequiredArgsConstructor
public class DeleteSysRoleByIdDomainServiceImpl implements DeleteSysRoleByIdDomainService {

    private final SysRoleDomainRepository sysRoleDomainRepository;

    private final PermissionRowCommandService permissionRowCommandService;

    private final PermissionColumnRuleCommandService permissionColumnRuleCommandService;

    private final OwnerRoleGuard ownerRoleGuard;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Mono<Void> deleteByIds(List<Long> ids) {
        return ownerRoleGuard.guard(ids)
                .then(Flux.fromIterable(ids)
                        .flatMap(id -> sysRoleDomainRepository.load(new RoleId(id))
                                .flatMap(domain -> {
                                    domain.delete();
                                    return sysRoleDomainRepository.save(domain);
                                }), ReactiveSecurityUtils.concurrency()).then())
                .then(permissionRowCommandService.cascadeDeleteByRoleIds(ids))
                .then(permissionColumnRuleCommandService.cascadeRemoveRoleIds(ids));
    }
}
