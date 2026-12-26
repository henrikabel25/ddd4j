package com.ddd4j.application.service.role;

import com.ddd4j.domain.CommandProcessor;
import com.ddd4j.domain.CommandProcessorRegister;
import com.ddd4j.domain.DomainEvent;
import com.ddd4j.domain.role.SysRoleDomain;
import com.ddd4j.domain.role.commands.SysRoleEventCommand;
import com.ddd4j.application.service.permissionColumn.PermissionColumnRuleApplicationService;
import com.ddd4j.application.service.permissionRow.PermissionRowApplicationService;
import com.ddd4j.domain.auth.ReactiveSecurityUtils;
import com.ddd4j.domain.event.ActionDomainEvent;
import com.ddd4j.domain.role.DeleteSysRoleByIdDomainService;
import com.ddd4j.domain.role.RoleId;
import com.ddd4j.domain.role.SysRoleDomainRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.transaction.ReactiveTransactionManager;
import org.springframework.transaction.reactive.TransactionalOperator;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import java.util.List;
import java.util.Objects;
import java.util.function.Supplier;

@Component
@RequiredArgsConstructor
public class DeleteSysRoleByIdDomainServiceImpl implements DeleteSysRoleByIdDomainService {

    private final SysRoleDomainRepository sysRoleDomainRepository;

    private final PermissionRowApplicationService permissionRowApplicationService;

    private final PermissionColumnRuleApplicationService permissionColumnRuleApplicationService;

    private final OwnerRoleGuard ownerRoleGuard;

    @Autowired(required = false)
    private ReactiveTransactionManager transactionManager;

    @Override
    public Mono<Void> deleteByIds(List<Long> ids) {
        List<Long> roleIds = ids == null ? List.of() : ids.stream().filter(Objects::nonNull).distinct().toList();
        if (roleIds.isEmpty()) {
            return Mono.empty();
        }
        return inTransaction(() -> ownerRoleGuard.guard(roleIds)
                .then(Flux.fromIterable(roleIds)
                        .flatMap(id -> sysRoleDomainRepository.load(new RoleId(id))
                                .flatMap(domain -> {
                                    SysRoleEventCommand command = new SysRoleEventCommand();
                                    command.setEventAction(ActionDomainEvent.DELETED);
                                    command.setEntityId(id);
                                    command.setId(id);
                                    CommandProcessor<SysRoleDomain, SysRoleEventCommand> processor =
                                            CommandProcessorRegister.mappingCommandProcessor(command);
                                    List<DomainEvent> events = processor.process(domain, command);
                                    for (DomainEvent event : events) {
                                        domain.apply(event);
                                    }
                                    return sysRoleDomainRepository.save(domain);
                                }), ReactiveSecurityUtils.concurrency()).then())
                .then(permissionRowApplicationService.cascadeDeleteByRoleIds(roleIds))
                .then(permissionColumnRuleApplicationService.cascadeRemoveRoleIds(roleIds)));
    }

    private <T> Mono<T> inTransaction(Supplier<Mono<T>> supplier) {
        if (transactionManager == null) {
            return supplier.get();
        }
        return TransactionalOperator.create(transactionManager).transactional(Mono.defer(supplier));
    }
}
