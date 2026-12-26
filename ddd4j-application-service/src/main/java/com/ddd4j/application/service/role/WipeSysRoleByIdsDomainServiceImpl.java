package com.ddd4j.application.service.role;

import com.ddd4j.domain.CommandProcessor;
import com.ddd4j.domain.role.SysRoleDomain;
import com.ddd4j.domain.CommandProcessorRegister;
import com.ddd4j.domain.DomainEvent;
import com.ddd4j.domain.user.SysUserRoleDomain;
import com.ddd4j.domain.user.commands.SysUserRoleEventCommand;
import com.ddd4j.application.service.common.WriteLookupQuerySupport;
import com.ddd4j.application.service.permissionColumn.PermissionColumnRuleApplicationService;
import com.ddd4j.application.service.permissionRow.PermissionRowApplicationService;
import com.ddd4j.domain.auth.ReactiveSecurityUtils;
import com.ddd4j.domain.event.ActionDomainEvent;
import com.ddd4j.domain.role.RoleId;
import com.ddd4j.domain.role.SysRoleDomainRepository;
import com.ddd4j.domain.role.WipeSysRoleByIdsDomainService;
import com.ddd4j.domain.role.commands.SysRoleEventCommand;
import com.ddd4j.domain.user.SysUserRoleDomainRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.transaction.ReactiveTransactionManager;
import org.springframework.transaction.reactive.TransactionalOperator;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.Supplier;

@Component
@RequiredArgsConstructor
public class WipeSysRoleByIdsDomainServiceImpl implements WipeSysRoleByIdsDomainService {

    private final SysRoleDomainRepository sysRoleDomainRepository;

    private final SysUserRoleDomainRepository sysUserRoleDomainRepository;

    private final PermissionRowApplicationService permissionRowApplicationService;

    private final PermissionColumnRuleApplicationService permissionColumnRuleApplicationService;

    private final OwnerRoleGuard ownerRoleGuard;

    @Autowired(required = false)
    private WriteLookupQuerySupport writeLookupQuerySupport;

    @Autowired(required = false)
    private ReactiveTransactionManager transactionManager;

    @Override
    public Mono<Void> deleteByIds(List<Long> ids) {
        List<Long> roleIdList = ids == null ? List.of() : ids.stream().filter(Objects::nonNull).distinct().toList();
        if (roleIdList.isEmpty()) {
            return Mono.empty();
        }
        Set<Long> roleIds = new HashSet<>(roleIdList);
        return inTransaction(() -> {
            if (writeLookupQuerySupport == null) {
                return Mono.error(new IllegalStateException("Write lookup support is unavailable"));
            }
            return ownerRoleGuard.guard(roleIdList)
                    .then(writeLookupQuerySupport.userRolesByRoles(roleIds)
                            .flatMapMany(Flux::fromIterable)
                            .filter(link -> link.getRoleId() != null && roleIds.contains(link.getRoleId().value()))
                            .concatMap(link -> {
                                SysUserRoleEventCommand command = new SysUserRoleEventCommand();
                                command.setEventAction(ActionDomainEvent.WIPED);
                                command.setEntityId(link.getUserRoleId().value());
                                command.setId(link.getUserRoleId().value());
                                CommandProcessor<SysUserRoleDomain, SysUserRoleEventCommand> processor =
                                        CommandProcessorRegister.mappingCommandProcessor(command);
                                List<DomainEvent> events = processor.process(link, command);
                                for (DomainEvent event : events) {
                                    link.apply(event);
                                }
                                return sysUserRoleDomainRepository.save(link);
                            })
                            .then())
                    .then(permissionRowApplicationService.cascadeWipeByRoleIds(roleIdList))
                    .then(permissionColumnRuleApplicationService.cascadeRemoveRoleIds(roleIdList))
                    .thenMany(Flux.fromIterable(roleIdList)
                            .concatMap(roleId -> sysRoleDomainRepository.load(new RoleId(roleId))
                                    .flatMap(domain -> {
                                        SysRoleEventCommand command = new SysRoleEventCommand();
                                        command.setEventAction(ActionDomainEvent.WIPED);
                                        command.setEntityId(roleId);
                                        command.setId(roleId);
                                        CommandProcessor<SysRoleDomain, SysRoleEventCommand> processor =
                                                CommandProcessorRegister.mappingCommandProcessor(command);
                                        List<DomainEvent> events = processor.process(domain, command);
                                        for (DomainEvent event : events) {
                                            domain.apply(event);
                                        }
                                        return sysRoleDomainRepository.save(domain);
                                    })))
                    .then();
        });
    }

    private <T> Mono<T> inTransaction(Supplier<Mono<T>> supplier) {
        if (transactionManager == null) {
            return supplier.get();
        }
        return TransactionalOperator.create(transactionManager).transactional(Mono.defer(supplier));
    }
}
