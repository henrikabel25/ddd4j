package com.ddd4j.application.service.user;

import com.ddd4j.domain.CommandProcessor;
import com.ddd4j.domain.CommandProcessorRegister;
import com.ddd4j.domain.DomainEvent;
import com.ddd4j.domain.user.SysUserDomain;
import com.ddd4j.domain.user.commands.SysUserEventCommand;
import com.ddd4j.application.service.permissionColumn.PermissionColumnRuleApplicationService;
import com.ddd4j.domain.auth.ReactiveSecurityUtils;
import com.ddd4j.domain.event.ActionDomainEvent;
import com.ddd4j.application.service.role.OwnerRoleGuard;
import com.ddd4j.domain.user.DeleteSysUserByIdDomainService;
import com.ddd4j.domain.user.SysUserDomainRepository;
import com.ddd4j.domain.user.UserId;
import com.ddd4j.domain.user.exception.UserNotFoundException;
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
public class DeleteSysUserByIdDomainServiceImpl implements DeleteSysUserByIdDomainService {

    private final SysUserDomainRepository sysUserDomainRepository;

    private final PermissionColumnRuleApplicationService permissionColumnRuleApplicationService;

    @Autowired(required = false)
    private OwnerRoleGuard ownerRoleGuard;

    @Autowired(required = false)
    private ReactiveTransactionManager transactionManager;

    @Override
    public Mono<Void> deleteByIds(List<Long> ids) {
        List<Long> userIds = ids == null ? List.of() : ids.stream().filter(Objects::nonNull).distinct().toList();
        if (userIds.isEmpty()) {
            return Mono.empty();
        }
        return inTransaction(() -> {
            Mono<Void> guard = ownerRoleGuard == null
                    ? Mono.empty() : ownerRoleGuard.guardUserInvalidation(userIds);
            return guard.then(Flux.fromIterable(userIds)
                            .flatMap(id -> sysUserDomainRepository.load(new UserId(id))
                                    .switchIfEmpty(Mono.error(new UserNotFoundException(id)))
                                    .flatMap(domain -> {
                                        SysUserEventCommand command = new SysUserEventCommand();
                                        command.setEventAction(ActionDomainEvent.DELETED);
                                        command.setEntityId(id);
                                        command.setId(id);
                                        CommandProcessor<SysUserDomain, SysUserEventCommand> processor =
                                                CommandProcessorRegister.mappingCommandProcessor(command);
                                        List<DomainEvent> events = processor.process(domain, command);
                                        for (DomainEvent event : events) {
                                            domain.apply(event);
                                        }
                                        return sysUserDomainRepository.save(domain);
                                    }), ReactiveSecurityUtils.concurrency())
                            .then(permissionColumnRuleApplicationService.cascadeRemoveUserIds(userIds)));
        });
    }

    private <T> Mono<T> inTransaction(Supplier<Mono<T>> supplier) {
        if (transactionManager == null) {
            return supplier.get();
        }
        return TransactionalOperator.create(transactionManager).transactional(Mono.defer(supplier));
    }
}
