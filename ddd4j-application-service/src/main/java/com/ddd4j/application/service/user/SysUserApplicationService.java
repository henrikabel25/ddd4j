package com.ddd4j.application.service.user;

import com.ddd4j.domain.CommandProcessor;
import com.ddd4j.domain.CommandProcessorRegister;
import com.ddd4j.domain.DomainEvent;
import com.ddd4j.domain.user.commands.SysUserEventCommand;
import com.ddd4j.application.service.permissionColumn.ColumnScopeWriteGuard;
import com.ddd4j.application.service.request.RequestIdApplicationService;
import com.ddd4j.application.service.role.OwnerRoleGuard;
import com.ddd4j.application.service.user.dto.SysUserCommand;
import com.ddd4j.domain.event.ActionDomainEvent;
import com.ddd4j.domain.user.*;
import com.ddd4j.domain.util.IdTemp;
import com.ddd4j.infrastructure.cache.util.ReactiveRedisCacheHelper;
import com.ddd4j.infrastructure.persistence.EventSourcedAggregateStore;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.ReactiveTransactionManager;
import org.springframework.transaction.reactive.TransactionalOperator;
import reactor.core.publisher.Mono;
import java.util.List;
import java.util.function.Supplier;

@Service
@RequiredArgsConstructor
public class SysUserApplicationService {

    private static final String CREATE_API = "/sys/user/create";

    private final SysUserDomainRepository sysUserDomainRepository;

    private final SysUserDomainFactory sysUserDomainFactory;

    private final WipeSysUserByIdsDomainService wipeSysUserByIdsDomainService;

    private final PasswordEncoder passwordEncoder;

    private final DeleteSysUserByIdDomainService deleteSysUserByIdDomainService;

    private final RestoreSysUserByIdDomainService restoreSysUserByIdDomainService;

    private final ColumnScopeWriteGuard columnScopeWriteGuard;

    private final ReactiveRedisCacheHelper reactiveRedisCacheHelper;

    @Autowired(required = false)
    private RequestIdApplicationService requestIdApplicationService;

    @Autowired(required = false)
    private EventSourcedAggregateStore eventSourcedAggregateStore;

    @Autowired(required = false)
    private OwnerRoleGuard ownerRoleGuard;

    @Autowired(required = false)
    private ReactiveTransactionManager transactionManager;

    public Mono<Long> createUser(SysUserEventCommand command) {
        if (command == null) {
            return Mono.empty();
        }
        if (command.getRequestId() == null) {
            command.setRequestId(IdTemp.generateId());
        }
        SysUserCommand guardCommand = new SysUserCommand();
        guardCommand.setUsername(command.getUsername());
        guardCommand.setPassword(command.getPassword());
        guardCommand.setPhone(command.getPhone());
        guardCommand.setAvatar(command.getAvatar());
        guardCommand.setEmail(command.getEmail());
        guardCommand.setSex(command.getSex());
        guardCommand.setLockStatus(command.getLockStatus());
        guardCommand.setDeptId(command.getDeptId());
        return columnScopeWriteGuard.guardCreate(SysUserCommand.class, guardCommand)
                .then(Mono.defer(() -> {
                    command.setUsername(guardCommand.getUsername());
                    command.setPassword(guardCommand.getPassword());
                    command.setPhone(guardCommand.getPhone());
                    command.setAvatar(guardCommand.getAvatar());
                    command.setEmail(guardCommand.getEmail());
                    command.setSex(guardCommand.getSex());
                    command.setLockStatus(guardCommand.getLockStatus());
                    command.setDeptId(guardCommand.getDeptId());
                    Long requestId = command.getRequestId();
                    return requestIdApplicationService.execute(requestId, CREATE_API,
                            () -> createUserEvent(command));
                }));
    }

    public Mono<Long> createUser(SysUserCommand command) {
        SysUserEventCommand eventCommand = new SysUserEventCommand();
        eventCommand.setEventAction(ActionDomainEvent.CREATED);
        eventCommand.setId(command.getId());
        eventCommand.setUsername(command.getUsername());
        eventCommand.setPassword(command.getPassword());
        eventCommand.setPhone(command.getPhone());
        eventCommand.setAvatar(command.getAvatar());
        eventCommand.setEmail(command.getEmail());
        eventCommand.setSex(command.getSex());
        eventCommand.setLockStatus(command.getLockStatus());
        eventCommand.setDeptId(command.getDeptId());
        return createUser(eventCommand);
    }

    private Mono<Long> createUserEvent(SysUserEventCommand command) {
        if (command.getEventAction() == null) {
            command.setEventAction(ActionDomainEvent.CREATED);
        }
        command.setPassword(passwordEncoder.encode(command.getPassword()));
        Account account = new Account();
        account.setUsername(new Username(command.getUsername()));
        account.setPassword(new Password(command.getPassword()));
        account.setPhone(command.getPhone());
        account.setEmail(command.getEmail());
        account.setLockStatus(command.getLockStatus());
        ExtendInfo extendInfo = new ExtendInfo();
        extendInfo.setAvatar(command.getAvatar());
        extendInfo.setSex(command.getSex());
        SysUserDomain domain = sysUserDomainFactory.newInstance(account, extendInfo, command.getDeptId());
        CommandProcessor<SysUserDomain, SysUserEventCommand> processor =
                CommandProcessorRegister.mappingCommandProcessor(command);
        List<DomainEvent> events = processor.process(domain, command);
        for (DomainEvent event : events) {
            domain.apply(event);
        }
        return sysUserDomainRepository.save(domain);
    }

    public Mono<Void> updateUser(SysUserCommand command) {
        return inTransaction(() -> columnScopeWriteGuard.requireUpdateKey(SysUserCommand.class, command)
                        .then(Mono.defer(() -> sysUserDomainRepository.load(new UserId(command.getId()))))
                        .flatMap(domain ->
                                columnScopeWriteGuard.guardUpdate(SysUserCommand.class, command, domain)
                                        .then(Mono.defer(() -> guardUserLock(command)))
                                        .then(Mono.defer(() -> updateUserEvent(command, domain)))))
                .then(Mono.defer(this::invalidateScopeCaches));
    }

    private Mono<Void> guardUserLock(SysUserCommand command) {
        if (ownerRoleGuard == null || command == null || command.getId() == null) {
            return Mono.empty();
        }
        boolean wouldLock = !Boolean.FALSE.equals(command.getLockStatus());
        if (!wouldLock) {
            return Mono.empty();
        }
        return ownerRoleGuard.guardUserInvalidation(List.of(command.getId()));
    }

    private <T> Mono<T> inTransaction(Supplier<Mono<T>> supplier) {
        if (transactionManager == null) {
            return supplier.get();
        }
        return TransactionalOperator.create(transactionManager).transactional(Mono.defer(supplier));
    }

    private Mono<Void> updateUserEvent(SysUserCommand command, SysUserDomain domain) {
        if (eventSourcedAggregateStore == null) {
            Account account = new Account();
            account.setUsername(new Username(command.getUsername()));
            String oldHash = domain.getAccount().getPassword().value();
            String submitted = command.getPassword();
            account.setPassword(submitted == null || submitted.isBlank() || submitted.equals(oldHash)
                    ? new Password(oldHash)
                    : new Password(passwordEncoder.encode(submitted)));
            account.setEmail(command.getEmail());
            account.setPhone(command.getPhone());
            account.setLockStatus(command.getLockStatus());

            ExtendInfo extendInfo = new ExtendInfo();
            extendInfo.setAvatar(command.getAvatar());
            extendInfo.setSex(command.getSex());

            domain.updateUser(account, extendInfo, command.getDeptId());
            return sysUserDomainRepository.save(domain).then();
        }
        SysUserEventCommand eventCommand = new SysUserEventCommand();
        eventCommand.setEventAction(ActionDomainEvent.UPDATED);
        eventCommand.setEntityId(command.getId());
        eventCommand.setId(command.getId());
        eventCommand.setUsername(command.getUsername());
        String oldHash = domain.getAccount().getPassword().value();
        String submitted = command.getPassword();
        eventCommand.setPassword(submitted == null || submitted.isBlank() || submitted.equals(oldHash)
                ? oldHash : passwordEncoder.encode(submitted));
        eventCommand.setPhone(command.getPhone());
        eventCommand.setAvatar(command.getAvatar());
        eventCommand.setEmail(command.getEmail());
        eventCommand.setSex(command.getSex());
        eventCommand.setLockStatus(command.getLockStatus());
        eventCommand.setDeptId(command.getDeptId());
        CommandProcessor<SysUserDomain, SysUserEventCommand> processor =
                CommandProcessorRegister.mappingCommandProcessor(eventCommand);
        List<DomainEvent> events = processor.process(domain, eventCommand);
        for (DomainEvent event : events) {
            domain.apply(event);
        }
        return sysUserDomainRepository.save(domain).then();
    }

    // user attribution (dept) feeds column/row scope cache resolution
    private Mono<Void> invalidateScopeCaches() {
        return reactiveRedisCacheHelper.deleteCache("col:scope:*").onErrorResume(e -> Mono.empty())
                .then(reactiveRedisCacheHelper.deleteCache("row:scope:*").onErrorResume(e -> Mono.empty()));
    }

    public Mono<Void> wipe(List<Long> ids) {
        return wipeSysUserByIdsDomainService.deleteByIds(ids);
    }

    public Mono<Void> delete(List<Long> ids) {
        return deleteSysUserByIdDomainService.deleteByIds(ids);
    }

    public Mono<Void> restore(List<Long> ids) {
        return restoreSysUserByIdDomainService.restoreByIds(ids);
    }
}
