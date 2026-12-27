package com.ddd4j.application.service.role;

import com.ddd4j.application.service.common.WriteLookupQuerySupport;
import com.ddd4j.application.service.permissionColumn.PermissionColumnRuleApplicationService;
import com.ddd4j.application.service.permissionRow.PermissionRowApplicationService;
import com.ddd4j.domain.datasource.DataSourceRoute;
import com.ddd4j.domain.event.ActionDomainEvent;
import com.ddd4j.domain.role.DeleteSysRoleByIdDomainService;
import com.ddd4j.domain.role.SysRoleDomain;
import com.ddd4j.domain.role.SysRoleDomainRepository;
import com.ddd4j.domain.user.SysUserRoleDomain;
import com.ddd4j.domain.user.SysUserRoleDomainRepository;
import com.ddd4j.infrastructure.cache.util.ReactiveRedisCacheHelper;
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
public class DeleteSysRoleByIdDomainServiceImpl implements DeleteSysRoleByIdDomainService {

    private final SysRoleDomainRepository sysRoleDomainRepository;

    private final PermissionRowApplicationService permissionRowApplicationService;

    private final PermissionColumnRuleApplicationService permissionColumnRuleApplicationService;

    private final OwnerRoleGuard ownerRoleGuard;

    @Autowired(required = false)
    private WriteLookupQuerySupport writeLookupQuerySupport;

    @Autowired(required = false)
    private SysUserRoleDomainRepository sysUserRoleDomainRepository;

    @Autowired(required = false)
    private ReactiveTransactionManager transactionManager;

    @Autowired(required = false)
    private ReactiveRedisCacheHelper reactiveRedisCacheHelper;

    @Override
    public Mono<Void> deleteByIds(List<Long> ids) {
        List<Long> roleIds = RoleWriteSupport.distinctIds(ids);
        if (roleIds.isEmpty()) {
            return Mono.empty();
        }
        return DataSourceRoute.write(inTransaction(() -> doDeleteEvent(roleIds)))
                .then(RoleWriteSupport.invalidateAfterCommit(reactiveRedisCacheHelper));
    }

    private Mono<Void> doDeleteEvent(List<Long> roleIds) {
        if (writeLookupQuerySupport == null) {
            return ownerRoleGuard.guard(roleIds)
                    .thenMany(Flux.fromIterable(roleIds)
                            .concatMap(id -> RoleWriteSupport.loadRole(sysRoleDomainRepository, id)
                                    .flatMap(domain -> RoleWriteSupport.saveRoleAction(
                                            sysRoleDomainRepository, domain, id, ActionDomainEvent.DELETED))))
                    .then(permissionRowApplicationService.cascadeDeleteByRoleIds(roleIds))
                    .then(permissionColumnRuleApplicationService.cascadeRemoveRoleIds(roleIds));
        }
        return RoleWriteSupport.lockOwnerGuard(writeLookupQuerySupport)
                .then(Mono.defer(() -> RoleWriteSupport.prefetchCascadeFacts(
                        sysRoleDomainRepository, writeLookupQuerySupport, roleIds)))
                .flatMap(facts -> {
                    List<RoleWriteSupport.LockTarget> locks =
                            RoleWriteSupport.buildCascadeLocks(roleIds, facts);
                    return RoleWriteSupport.lockOrdered(writeLookupQuerySupport, locks)
                            .then(Mono.defer(() -> loadActiveTargetRoles(roleIds)))
                            .flatMap(targets -> ownerRoleGuard.guard(roleIds)
                                    .then(Mono.defer(() -> loadRoleLinks(roleIds)))
                                    .flatMap(links -> persistDelete(targets, links)))
                            .then(permissionRowApplicationService.cascadeDeleteByRoleIds(roleIds))
                            .then(permissionColumnRuleApplicationService.cascadeRemoveRoleIds(roleIds));
                });
    }

    private Mono<List<RoleWriteSupport.TargetRole>> loadActiveTargetRoles(List<Long> roleIds) {
        return Flux.fromIterable(roleIds)
                .concatMap(id -> RoleWriteSupport.loadRole(sysRoleDomainRepository, id)
                        .switchIfEmpty(Mono.error(new IllegalArgumentException("role not found: " + id)))
                        .flatMap(domain -> {
                            if (domain.getRoleBasicInfo() == null) {
                                return Mono.error(new IllegalArgumentException("role not found: " + id));
                            }
                            if (Boolean.TRUE.equals(domain.getDeleteStatus())) {
                                return Mono.error(new IllegalArgumentException("role is not active: " + id));
                            }
                            return Mono.just(new RoleWriteSupport.TargetRole(id, domain));
                        }))
                .collectList();
    }

    private Mono<List<SysUserRoleDomain>> loadRoleLinks(List<Long> roleIds) {
        if (writeLookupQuerySupport == null) {
            return Mono.just(List.of());
        }
        Set<Long> roleIdSet = new HashSet<>(roleIds);
        return RoleWriteSupport.safeList(writeLookupQuerySupport.userRolesByRoles(roleIds))
                .map(links -> links.stream()
                        .filter(Objects::nonNull)
                        .filter(link -> link.getRoleId() != null
                                && link.getRoleId().value() != null
                                && roleIdSet.contains(link.getRoleId().value()))
                        .toList());
    }

    private Mono<Void> persistDelete(List<RoleWriteSupport.TargetRole> targets, List<SysUserRoleDomain> links) {
        Mono<Void> roleOps = Flux.fromIterable(targets)
                .concatMap(target -> RoleWriteSupport.saveRoleAction(
                        sysRoleDomainRepository, target.domain(), target.roleId(), ActionDomainEvent.DELETED))
                .then();
        Mono<Void> linkOps = Flux.fromIterable(links)
                .filter(link -> !Boolean.TRUE.equals(link.getDeleteStatus()))
                .concatMap(this::deleteLink)
                .then();
        return roleOps.then(linkOps);
    }

    private Mono<Void> deleteLink(SysUserRoleDomain link) {
        if (sysUserRoleDomainRepository == null) {
            return Mono.error(new IllegalStateException("User role event repository is unavailable"));
        }
        if (link.getUserRoleId() == null || link.getUserRoleId().value() == null) {
            return Mono.error(new IllegalStateException("User role link id is unavailable"));
        }
        return RoleWriteSupport.saveLinkAction(sysUserRoleDomainRepository, link,
                link.getUserRoleId().value(), ActionDomainEvent.DELETED);
    }

    private <T> Mono<T> inTransaction(Supplier<Mono<T>> supplier) {
        if (transactionManager == null) {
            return supplier.get();
        }
        return TransactionalOperator.create(transactionManager).transactional(Mono.defer(supplier));
    }
}
