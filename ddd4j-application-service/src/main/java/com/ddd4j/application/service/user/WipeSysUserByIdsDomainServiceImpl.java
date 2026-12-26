package com.ddd4j.application.service.user;

import com.ddd4j.application.service.common.WriteLookupQuerySupport;
import com.ddd4j.application.service.role.OwnerRoleGuard;
import com.ddd4j.domain.CommandProcessor;
import com.ddd4j.domain.user.SysUserPostDomain;
import com.ddd4j.domain.user.SysUserDomain;
import com.ddd4j.domain.CommandProcessorRegister;
import com.ddd4j.domain.DomainEvent;
import com.ddd4j.domain.user.SysUserRoleDomain;
import com.ddd4j.domain.user.commands.SysUserRoleEventCommand;
import com.ddd4j.application.service.permissionColumn.PermissionColumnRuleApplicationService;
import com.ddd4j.domain.auth.ReactiveSecurityUtils;
import com.ddd4j.domain.event.ActionDomainEvent;
import com.ddd4j.domain.user.SysUserDomainRepository;
import com.ddd4j.domain.user.SysUserPostDomainRepository;
import com.ddd4j.domain.user.SysUserRoleDomainRepository;
import com.ddd4j.domain.user.UserId;
import com.ddd4j.domain.user.WipeSysUserByIdsDomainService;
import com.ddd4j.domain.user.commands.SysUserEventCommand;
import com.ddd4j.domain.user.commands.SysUserPostEventCommand;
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
public class WipeSysUserByIdsDomainServiceImpl implements WipeSysUserByIdsDomainService {

    private final SysUserDomainRepository sysUserDomainRepository;

    private final SysUserRoleDomainRepository sysUserRoleDomainRepository;

    private final SysUserPostDomainRepository sysUserPostDomainRepository;

    private final PermissionColumnRuleApplicationService permissionColumnRuleApplicationService;

    @Autowired(required = false)
    private WriteLookupQuerySupport writeLookupQuerySupport;

    @Autowired(required = false)
    private OwnerRoleGuard ownerRoleGuard;

    @Autowired(required = false)
    private ReactiveTransactionManager transactionManager;

    @Override
    public Mono<Void> deleteByIds(List<Long> ids) {
        List<Long> userIdList = ids == null ? List.of() : ids.stream().filter(Objects::nonNull).distinct().toList();
        if (userIdList.isEmpty()) {
            return Mono.empty();
        }
        Set<Long> userIds = new HashSet<>(userIdList);
        return inTransaction(() -> {
            if (writeLookupQuerySupport == null) {
                return Mono.error(new IllegalStateException("Write lookup support is unavailable"));
            }
            Mono<Void> guard = ownerRoleGuard == null
                    ? Mono.empty() : ownerRoleGuard.guardUserInvalidation(userIdList);
            return guard.then(writeLookupQuerySupport.userRolesByUsers(userIds)
                            .flatMapMany(Flux::fromIterable)
                            .filter(link -> link.getUserId() != null && userIds.contains(link.getUserId().value()))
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
                            .thenMany(writeLookupQuerySupport.userPostsByUsers(userIds)
                                    .flatMapMany(Flux::fromIterable)
                                    .filter(link -> link.getUserPostInfo() != null
                                            && userIds.contains(link.getUserPostInfo().userId()))
                                    .concatMap(link -> {
                                        SysUserPostEventCommand command = new SysUserPostEventCommand();
                                        command.setEventAction(ActionDomainEvent.WIPED);
                                        command.setEntityId(link.getId().value());
                                        command.setId(link.getId().value());
                                        CommandProcessor<SysUserPostDomain, SysUserPostEventCommand> processor =
                                                CommandProcessorRegister.mappingCommandProcessor(command);
                                        List<DomainEvent> events = processor.process(link, command);
                                        for (DomainEvent event : events) {
                                            link.apply(event);
                                        }
                                        return sysUserPostDomainRepository.save(link);
                                    }))
                            .then(permissionColumnRuleApplicationService.cascadeRemoveUserIds(userIdList))
                            .thenMany(Flux.fromIterable(userIdList)
                                    .concatMap(userId -> sysUserDomainRepository.load(new UserId(userId))
                                            .flatMap(domain -> {
                                                SysUserEventCommand command = new SysUserEventCommand();
                                                command.setEventAction(ActionDomainEvent.WIPED);
                                                command.setEntityId(userId);
                                                command.setId(userId);
                                                CommandProcessor<SysUserDomain, SysUserEventCommand> processor =
                                                        CommandProcessorRegister.mappingCommandProcessor(command);
                                                List<DomainEvent> events = processor.process(domain, command);
                                                for (DomainEvent event : events) {
                                                    domain.apply(event);
                                                }
                                                return sysUserDomainRepository.save(domain);
                                            })))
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
