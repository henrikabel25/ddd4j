package com.ddd4j.application.service.role;

import com.ddd4j.domain.CommandProcessor;
import com.ddd4j.domain.CommandProcessorRegister;
import com.ddd4j.domain.DomainEvent;
import com.ddd4j.domain.role.commands.SysRoleEventCommand;
import com.ddd4j.application.service.common.WriteLookupQuerySupport;
import com.ddd4j.application.service.permissionColumn.ColumnScopeWriteGuard;
import com.ddd4j.application.service.request.RequestIdApplicationService;
import com.ddd4j.application.service.role.dto.SysRoleCommand;
import com.ddd4j.domain.event.ActionDomainEvent;
import com.ddd4j.domain.role.*;
import com.ddd4j.domain.util.IdTemp;
import com.ddd4j.infrastructure.cache.util.ReactiveRedisCacheHelper;
import com.ddd4j.infrastructure.persistence.EventSourcedAggregateStore;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.ReactiveTransactionManager;
import org.springframework.transaction.reactive.TransactionalOperator;
import reactor.core.publisher.Mono;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Supplier;

@Service
@RequiredArgsConstructor
public class SysRoleApplicationService {

    private static final String CREATE_API = "/sys/role/create";

    private final SysRoleDomainRepository sysRoleDomainRepository;

    private final SysRoleDomainFactory sysRoleDomainFactory;

    private final WipeSysRoleByIdsDomainService wipeSysRoleByIdsDomainService;

    private final DeleteSysRoleByIdDomainService deleteSysRoleByIdDomainService;

    private final RestoreSysRoleByIdDomainService restoreSysRoleByIdDomainService;

    private final ColumnScopeWriteGuard columnScopeWriteGuard;

    @Autowired(required = false)
    private RequestIdApplicationService requestIdApplicationService;

    @Autowired(required = false)
    private EventSourcedAggregateStore eventSourcedAggregateStore;

    @Autowired(required = false)
    private WriteLookupQuerySupport writeLookupQuerySupport;

    @Autowired(required = false)
    private ReactiveTransactionManager transactionManager;

    @Autowired(required = false)
    private ReactiveRedisCacheHelper reactiveRedisCacheHelper;

    private boolean eventMode() {
        return eventSourcedAggregateStore != null;
    }

    private <T> Mono<T> inTransaction(Supplier<Mono<T>> supplier) {
        if (transactionManager == null) {
            return supplier.get();
        }
        return TransactionalOperator.create(transactionManager).transactional(Mono.defer(supplier));
    }

    public Mono<Long> createRole(SysRoleEventCommand command) {
        if (command == null) {
            return Mono.empty();
        }
        if (command.getRequestId() == null) {
            command.setRequestId(IdTemp.generateId());
        }
        SysRoleCommand guardCommand = new SysRoleCommand();
        guardCommand.setRoleName(command.getRoleName());
        guardCommand.setRoleCode(command.getRoleCode());
        guardCommand.setRoleDesc(command.getRoleDesc());
        guardCommand.setRoleStatus(command.getRoleStatus());
        guardCommand.setDeptId(command.getDeptId());
        return columnScopeWriteGuard.guardCreate(SysRoleCommand.class, guardCommand)
                .then(Mono.defer(() -> {
                    command.setRoleName(guardCommand.getRoleName());
                    command.setRoleCode(guardCommand.getRoleCode());
                    command.setRoleDesc(guardCommand.getRoleDesc());
                    command.setRoleStatus(guardCommand.getRoleStatus());
                    command.setDeptId(guardCommand.getDeptId());
                    Mono<Long> action = createRoleEvent(command);
                    if (requestIdApplicationService == null) {
                        return action;
                    }
                    Long requestId = command.getRequestId();
                    return requestIdApplicationService.execute(requestId, CREATE_API, () -> action);
                }));
    }

    public Mono<Long> createRole(SysRoleCommand command) {
        if (!eventMode()) {
            return columnScopeWriteGuard.guardCreate(SysRoleCommand.class, command)
                    .then(Mono.defer(() -> {
                        RoleBasicInfo roleBasicInfo = new RoleBasicInfo(command.getRoleName(), command.getRoleCode(), false);
                        RoleExtendInfo roleExtendInfo = new RoleExtendInfo(command.getRoleDesc(), command.getRoleStatus());
                        SysRoleDomain domain = sysRoleDomainFactory.newInstance(new RoleId(command.getId()),
                                roleBasicInfo, roleExtendInfo, command.getDeptId());
                        domain.create();
                        return sysRoleDomainRepository.save(domain);
                    }));
        }
        SysRoleEventCommand eventCommand = new SysRoleEventCommand();
        eventCommand.setEventAction(ActionDomainEvent.CREATED);
        eventCommand.setId(command.getId());
        eventCommand.setRoleName(command.getRoleName());
        eventCommand.setRoleCode(command.getRoleCode());
        eventCommand.setRoleDesc(command.getRoleDesc());
        eventCommand.setRoleStatus(command.getRoleStatus());
        eventCommand.setDeptId(command.getDeptId());
        return createRole(eventCommand);
    }

    private Mono<Long> createRoleEvent(SysRoleEventCommand command) {
        if (command.getEventAction() == null) {
            command.setEventAction(ActionDomainEvent.CREATED);
        }
        if (command.getRequestId() == null) {
            command.setRequestId(IdTemp.generateId());
        }
        return inTransaction(() -> {
            RoleBasicInfo basicInfo = new RoleBasicInfo(command.getRoleName(), command.getRoleCode(), false);
            RoleExtendInfo extendInfo = new RoleExtendInfo(command.getRoleDesc(), command.getRoleStatus());
            SysRoleDomain domain = sysRoleDomainFactory.newInstance(new RoleId(command.getId()), basicInfo,
                    extendInfo, command.getDeptId());
            CommandProcessor<SysRoleDomain, SysRoleEventCommand> processor =
                    CommandProcessorRegister.mappingCommandProcessor(command);
            List<DomainEvent> events = processor.process(domain, command);
            for (DomainEvent event : events) {
                domain.apply(event);
            }
            if (!eventMode()) {
                return sysRoleDomainRepository.save(domain);
            }
            if (writeLookupQuerySupport == null) {
                return Mono.error(new IllegalStateException("Write lookup support is unavailable"));
            }
            Long newId = domain.getRoleId() != null ? domain.getRoleId().value() : command.getId();
            String roleCode = domain.getRoleBasicInfo() != null
                    ? domain.getRoleBasicInfo().roleCode() : command.getRoleCode();
            List<RoleWriteSupport.LockTarget> locks = new ArrayList<>();
            RoleWriteSupport.addRoleCoreLocks(locks, newId, roleCode);
            return RoleWriteSupport.lockOrdered(writeLookupQuerySupport, locks)
                    .then(requireRoleCodeFree(roleCode, newId))
                    .then(sysRoleDomainRepository.save(domain));
        }).flatMap(id -> RoleWriteSupport.invalidateAfterCommit(reactiveRedisCacheHelper).thenReturn(id));
    }

    private Mono<Void> requireRoleCodeFree(String roleCode, Long selfId) {
        if (roleCode == null || writeLookupQuerySupport == null) {
            return Mono.empty();
        }
        return RoleWriteSupport.safeList(writeLookupQuerySupport.rolesByCode(roleCode))
                .flatMap(candidates -> {
                    boolean duplicate = candidates.stream()
                            .filter(Objects::nonNull)
                            .filter(role -> role.getRoleBasicInfo() != null)
                            .filter(role -> roleCode.equals(role.getRoleBasicInfo().roleCode()))
                            .anyMatch(role -> role.getRoleId() == null
                                    || role.getRoleId().value() == null
                                    || selfId == null
                                    || !selfId.equals(role.getRoleId().value()));
                    return duplicate
                            ? Mono.error(new IllegalArgumentException("role code already exists: " + roleCode))
                            : Mono.empty();
                });
    }

    public Mono<Void> updateRole(SysRoleCommand command) {
        if (!eventMode()) {
            return columnScopeWriteGuard.requireUpdateKey(SysRoleCommand.class, command)
                            .then(Mono.defer(() -> sysRoleDomainRepository.load(new RoleId(command.getId()))))
                    .flatMap(domain ->
                            columnScopeWriteGuard.guardUpdate(SysRoleCommand.class, command, domain)
                    .then(Mono.defer(() -> updateRoleEvent(command, domain))))
                    .then();
        }
        return inTransaction(() -> columnScopeWriteGuard.requireUpdateKey(SysRoleCommand.class, command)
                .then(Mono.defer(() -> RoleWriteSupport.loadRole(sysRoleDomainRepository, command.getId())))
                .switchIfEmpty(Mono.error(new IllegalArgumentException("role not found: " + command.getId())))
                .flatMap(preDomain -> validateRoleForUpdate(command, preDomain)
                        .then(columnScopeWriteGuard.guardUpdate(SysRoleCommand.class, command, preDomain))
                        .then(Mono.defer(() -> doUpdateRoleEvent(command, preDomain)))))
                .then(RoleWriteSupport.invalidateAfterCommit(reactiveRedisCacheHelper));
    }

    private Mono<Void> validateRoleForUpdate(SysRoleCommand command, SysRoleDomain domain) {
        if (domain.getRoleBasicInfo() == null) {
            return Mono.error(new IllegalArgumentException("role not found: " + command.getId()));
        }
        if (Boolean.TRUE.equals(domain.getDeleteStatus())) {
            return Mono.error(new IllegalArgumentException("role is not active: " + command.getId()));
        }
        if (command.getVersion() != null && domain.getVersion() != null
                && !Objects.equals(command.getVersion(), domain.getVersion())) {
            return Mono.error(new IllegalArgumentException("role version conflict: " + command.getId()));
        }
        return Mono.empty();
    }

    private Mono<Long> doUpdateRoleEvent(SysRoleCommand command, SysRoleDomain preDomain) {
        if (writeLookupQuerySupport == null) {
            return Mono.error(new IllegalStateException("Write lookup support is unavailable"));
        }
        boolean owner = preDomain.getRoleBasicInfo() != null
                && Boolean.TRUE.equals(preDomain.getRoleBasicInfo().roleOwner());
        new RoleBasicInfo(command.getRoleName(), command.getRoleCode(), owner);
        new RoleExtendInfo(command.getRoleDesc(), command.getRoleStatus());
        String oldCode = preDomain.getRoleBasicInfo() != null
                ? preDomain.getRoleBasicInfo().roleCode() : null;
        List<RoleWriteSupport.LockTarget> locks = new ArrayList<>();
        RoleWriteSupport.addRoleCoreLocks(locks, command.getId(), oldCode);
        RoleWriteSupport.addRoleCoreLocks(locks, command.getId(), command.getRoleCode());
        if (owner) {
            RoleWriteSupport.addRoleOwnerLock(locks);
        }
        Mono<Void> ownerGuardLock = owner
                ? RoleWriteSupport.lockOwnerGuard(writeLookupQuerySupport)
                : Mono.empty();
        return ownerGuardLock
                .then(RoleWriteSupport.lockOrdered(writeLookupQuerySupport, locks))
                .then(Mono.defer(() -> RoleWriteSupport.loadRole(sysRoleDomainRepository, command.getId())))
                .switchIfEmpty(Mono.error(new IllegalArgumentException("role not found: " + command.getId())))
                .flatMap(domain -> validateRoleForUpdate(command, domain)
                        .then(requireRoleCodeFree(command.getRoleCode(), command.getId()))
                        .then(Mono.defer(() -> persistRoleUpdate(command, domain))));
    }

    private Mono<Long> persistRoleUpdate(SysRoleCommand command, SysRoleDomain domain) {
        SysRoleEventCommand eventCommand = new SysRoleEventCommand();
        eventCommand.setEventAction(ActionDomainEvent.UPDATED);
        eventCommand.setEntityId(command.getId());
        eventCommand.setId(command.getId());
        eventCommand.setRoleName(command.getRoleName());
        eventCommand.setRoleCode(command.getRoleCode());
        eventCommand.setRoleDesc(command.getRoleDesc());
        eventCommand.setRoleStatus(command.getRoleStatus());
        eventCommand.setRoleOwner(domain.getRoleBasicInfo() != null
                && Boolean.TRUE.equals(domain.getRoleBasicInfo().roleOwner()));
        eventCommand.setDeptId(command.getDeptId());
        CommandProcessor<SysRoleDomain, SysRoleEventCommand> processor =
                CommandProcessorRegister.mappingCommandProcessor(eventCommand);
        List<DomainEvent> events = processor.process(domain, eventCommand);
        for (DomainEvent event : events) {
            domain.apply(event);
        }
        return sysRoleDomainRepository.save(domain);
    }

    private Mono<Void> updateRoleEvent(SysRoleCommand command, SysRoleDomain domain) {
        if (!eventMode()) {
            RoleBasicInfo roleBasicInfo = new RoleBasicInfo(command.getRoleName(), command.getRoleCode(),
                    domain.getRoleBasicInfo().roleOwner());
            RoleExtendInfo roleExtendInfo = new RoleExtendInfo(command.getRoleDesc(), command.getRoleStatus());
            domain.updateRole(roleBasicInfo, roleExtendInfo, command.getDeptId());
            return sysRoleDomainRepository.save(domain).then();
        }
        return persistRoleUpdate(command, domain).then();
    }

    public Mono<Void> deleteRole(List<Long> ids) {
        return deleteSysRoleByIdDomainService.deleteByIds(ids);
    }

    public Mono<Void> restore(List<Long> ids) {
        return restoreSysRoleByIdDomainService.restoreByIds(ids);
    }

    public Mono<Void> wipe(List<Long> ids) {
        return wipeSysRoleByIdsDomainService.deleteByIds(ids);
    }
}
