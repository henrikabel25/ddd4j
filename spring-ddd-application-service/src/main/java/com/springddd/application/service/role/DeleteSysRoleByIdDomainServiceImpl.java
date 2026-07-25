package com.springddd.application.service.role;

import com.springddd.application.service.permissionRow.PermissionRowCommandService;
import com.springddd.domain.auth.ReactiveSecurityUtils;
import com.springddd.domain.role.DeleteSysRoleByIdDomainService;
import com.springddd.domain.role.RoleId;
import com.springddd.domain.role.SysRoleDomainRepository;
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

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Mono<Void> deleteByIds(List<Long> ids) {
        return Flux.fromIterable(ids)
                .flatMap(id -> sysRoleDomainRepository.load(new RoleId(id))
                        .flatMap(domain -> {
                            domain.delete();
                            return sysRoleDomainRepository.save(domain);
                        }), ReactiveSecurityUtils.concurrency()).then()
                .then(permissionRowCommandService.cascadeDeleteByRoleIds(ids));
    }
}
