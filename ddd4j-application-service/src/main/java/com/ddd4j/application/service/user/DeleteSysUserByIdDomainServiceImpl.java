package com.ddd4j.application.service.user;

import com.ddd4j.application.service.permissionColumn.PermissionColumnRuleCommandService;
import com.ddd4j.domain.auth.ReactiveSecurityUtils;
import com.ddd4j.domain.user.DeleteSysUserByIdDomainService;
import com.ddd4j.domain.user.SysUserDomainRepository;
import com.ddd4j.domain.user.UserId;
import com.ddd4j.domain.user.exception.UserNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.List;

@Component
@RequiredArgsConstructor
public class DeleteSysUserByIdDomainServiceImpl implements DeleteSysUserByIdDomainService {

    private final SysUserDomainRepository sysUserDomainRepository;

    private final PermissionColumnRuleCommandService permissionColumnRuleCommandService;

    @Override
    public Mono<Void> deleteByIds(List<Long> ids) {
        return Flux.fromIterable(ids)
                .flatMap(id -> sysUserDomainRepository.load(new UserId(id))
                        .switchIfEmpty(Mono.error(new UserNotFoundException(id)))
                        .flatMap(domain -> {
                            domain.delete();
                            return sysUserDomainRepository.save(domain);
                        }), ReactiveSecurityUtils.concurrency())
                .then(permissionColumnRuleCommandService.cascadeRemoveUserIds(ids));
    }
}
