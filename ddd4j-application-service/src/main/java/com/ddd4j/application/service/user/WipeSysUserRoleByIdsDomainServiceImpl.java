package com.ddd4j.application.service.user;

import com.ddd4j.application.service.role.OwnerRoleGuard;
import com.ddd4j.domain.CommandProcessor;
import com.ddd4j.domain.CommandProcessorRegister;
import com.ddd4j.domain.DomainEvent;
import com.ddd4j.domain.user.SysUserRoleDomain;
import com.ddd4j.domain.user.commands.SysUserRoleEventCommand;
import com.ddd4j.domain.auth.ReactiveSecurityUtils;
import com.ddd4j.domain.event.ActionDomainEvent;
import com.ddd4j.domain.user.SysUserRoleDomainRepository;
import com.ddd4j.domain.user.UserRoleId;
import com.ddd4j.domain.user.WipeSysUserRoleByIdsDomainService;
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
public class WipeSysUserRoleByIdsDomainServiceImpl implements WipeSysUserRoleByIdsDomainService {

    private final SysUserRoleDomainRepository sysUserRoleDomainRepository;

    @Autowired(required = false)
    private OwnerRoleGuard ownerRoleGuard;

    @Autowired(required = false)
    private ReactiveTransactionManager transactionManager;

    @Override
    public Mono<Void> deleteByIds(List<Long> ids) {
        List<Long> linkIds = ids == null ? List.of() : ids.stream().filter(Objects::nonNull).distinct().toList();
        if (linkIds.isEmpty()) {
            return Mono.empty();
        }
        return inTransaction(() -> {
            Mono<Void> guard = ownerRoleGuard == null
                    ? Mono.empty() : ownerRoleGuard.guardUserRoleRemoval(linkIds);
            return guard.then(Flux.fromIterable(linkIds)
                            .flatMap(id -> sysUserRoleDomainRepository.load(new UserRoleId(id))
                                    .flatMap(domain -> {
                                        SysUserRoleEventCommand command = new SysUserRoleEventCommand();
                                        command.setEventAction(ActionDomainEvent.WIPED);
                                        command.setEntityId(id);
                                        command.setId(id);
                                        CommandProcessor<SysUserRoleDomain, SysUserRoleEventCommand> processor =
                                                CommandProcessorRegister.mappingCommandProcessor(command);
                                        List<DomainEvent> events = processor.process(domain, command);
                                        for (DomainEvent event : events) {
                                            domain.apply(event);
                                        }
                                        return sysUserRoleDomainRepository.save(domain);
                                    }), ReactiveSecurityUtils.concurrency())
                            .then());
        });
    }

    private <T> Mono<T> inTransaction(Supplier<Mono<T>> supplier) {
        if (transactionManager == null) {
            return supplier.get();
        }
        return TransactionalOperator.create(transactionManager).transactional(Mono.defer(supplier));
    }
}
