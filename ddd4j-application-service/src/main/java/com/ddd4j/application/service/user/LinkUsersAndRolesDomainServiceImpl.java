package com.ddd4j.application.service.user;

import com.ddd4j.application.service.common.WriteLookupQuerySupport;
import com.ddd4j.application.service.role.OwnerRoleGuard;
import com.ddd4j.domain.CommandProcessor;
import com.ddd4j.domain.CommandProcessorRegister;
import com.ddd4j.domain.DomainEvent;
import com.ddd4j.domain.user.commands.SysUserRoleEventCommand;
import com.ddd4j.domain.event.ActionDomainEvent;
import com.ddd4j.domain.role.RoleId;
import com.ddd4j.domain.user.*;
import com.ddd4j.infrastructure.cache.util.ReactiveRedisCacheHelper;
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
public class LinkUsersAndRolesDomainServiceImpl implements LinkUsersAndRolesDomainService {

    private final SysUserRoleDomainRepository sysUserRoleDomainRepository;

    private final SysUserRoleDomainFactory sysUserRoleDomainFactory;

    private final ReactiveRedisCacheHelper reactiveRedisCacheHelper;

    @Autowired(required = false)
    private WriteLookupQuerySupport writeLookupQuerySupport;

    @Autowired(required = false)
    private OwnerRoleGuard ownerRoleGuard;

    @Autowired(required = false)
    private ReactiveTransactionManager transactionManager;

    @Override
    public Mono<Void> link(Long userId, List<Long> roleIds) {
        if (userId == null) {
            return Mono.error(new IllegalArgumentException("userId must not be null"));
        }
        List<Long> desiredRoleIds = roleIds == null ? List.of()
                : roleIds.stream().filter(Objects::nonNull).distinct().toList();
        return inTransaction(() -> {
                    if (writeLookupQuerySupport == null) {
                        return Mono.error(new IllegalStateException("Write lookup support is unavailable"));
                    }
                    Mono<Void> guard = ownerRoleGuard == null ? Mono.empty()
                            : ownerRoleGuard.guardUserRoleReplacement(userId, desiredRoleIds);
                    return guard.then(writeLookupQuerySupport.userRolesByUser(userId)
                            .flatMapMany(Flux::fromIterable)
                            .filter(domain -> domain.getUserId() != null
                                    && userId.equals(domain.getUserId().value()))
                            .concatMap(domain -> {
                                SysUserRoleEventCommand command = new SysUserRoleEventCommand();
                                command.setEventAction(ActionDomainEvent.WIPED);
                                command.setEntityId(domain.getUserRoleId().value());
                                command.setId(domain.getUserRoleId().value());
                                CommandProcessor<SysUserRoleDomain, SysUserRoleEventCommand> processor =
                                        CommandProcessorRegister.mappingCommandProcessor(command);
                                List<DomainEvent> events = processor.process(domain, command);
                                for (DomainEvent event : events) {
                                    domain.apply(event);
                                }
                                return sysUserRoleDomainRepository.save(domain);
                            })
                            .thenMany(Flux.fromIterable(desiredRoleIds)
                                    .concatMap(roleId -> {
                                        SysUserRoleDomain domain = sysUserRoleDomainFactory.newInstance(
                                                new UserId(userId), new RoleId(roleId), null);
                                        SysUserRoleEventCommand command = new SysUserRoleEventCommand();
                                        command.setEventAction(ActionDomainEvent.CREATED);
                                        command.setUserId(userId);
                                        command.setRoleId(roleId);
                                        CommandProcessor<SysUserRoleDomain, SysUserRoleEventCommand> processor =
                                                CommandProcessorRegister.mappingCommandProcessor(command);
                                        List<DomainEvent> events = processor.process(domain, command);
                                        for (DomainEvent event : events) {
                                            domain.apply(event);
                                        }
                                        return sysUserRoleDomainRepository.save(domain);
                                    }))
                            .then());
                })
                .then(Mono.defer(this::invalidateSubjectLinkCaches));
    }

    private <T> Mono<T> inTransaction(Supplier<Mono<T>> supplier) {
        if (transactionManager == null) {
            return supplier.get();
        }
        return TransactionalOperator.create(transactionManager).transactional(Mono.defer(supplier));
    }

    private Mono<Void> invalidateSubjectLinkCaches() {
        return reactiveRedisCacheHelper.deleteCache("col:scope:*").onErrorResume(e -> Mono.empty())
                .then(reactiveRedisCacheHelper.deleteCache("row:scope:*").onErrorResume(e -> Mono.empty()))
                .then(reactiveRedisCacheHelper.deleteCache("user:*:menuWithPermissions").onErrorResume(e -> Mono.empty()))
                .then(reactiveRedisCacheHelper.deleteCache("user:*:menuWithoutPermissions").onErrorResume(e -> Mono.empty()))
                .then(reactiveRedisCacheHelper.deleteCache("auth:user:detail:*").onErrorResume(e -> Mono.empty()));
    }
}
