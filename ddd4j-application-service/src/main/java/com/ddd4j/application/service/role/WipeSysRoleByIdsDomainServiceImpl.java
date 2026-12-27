package com.ddd4j.application.service.role;

import com.ddd4j.application.service.common.WriteLookupQuerySupport;
import com.ddd4j.application.service.permissionColumn.PermissionColumnRuleApplicationService;
import com.ddd4j.application.service.permissionRow.PermissionRowApplicationService;
import com.ddd4j.domain.datasource.DataSourceRoute;
import com.ddd4j.domain.event.ActionDomainEvent;
import com.ddd4j.domain.role.SysRoleDomainRepository;
import com.ddd4j.domain.role.WipeSysRoleByIdsDomainService;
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

    @Autowired(required = false)
    private ReactiveRedisCacheHelper reactiveRedisCacheHelper;

    @Override
    public Mono<Void> deleteByIds(List<Long> ids) {
        List<Long> roleIdList = RoleWriteSupport.distinctIds(ids);
        if (roleIdList.isEmpty()) {
            return Mono.empty();
        }
        return DataSourceRoute.write(inTransaction(() -> doWipeEvent(roleIdList)))
                .then(RoleWriteSupport.invalidateAfterCommit(reactiveRedisCacheHelper));
    }

    private Mono<Void> doWipeEvent(List<Long> roleIdList) {
        if (writeLookupQuerySupport == null) {
            return Mono.error(new IllegalStateException("Write lookup support is unavailable"));
        }
        return RoleWriteSupport.lockOwnerGuard(writeLookupQuerySupport)
                .then(Mono.defer(() -> RoleWriteSupport.prefetchCascadeFacts(
                        sysRoleDomainRepository, writeLookupQuerySupport, roleIdList)))
                .flatMap(facts -> {
                    List<RoleWriteSupport.LockTarget> locks =
                            RoleWriteSupport.buildCascadeLocks(roleIdList, facts);
                    return RoleWriteSupport.lockOrdered(writeLookupQuerySupport, locks)
                            .then(Mono.defer(() -> loadTargetRoles(roleIdList)))
                            .flatMap(targets -> ownerRoleGuard.guard(roleIdList)
                                    .then(Mono.defer(() -> loadRoleLinks(roleIdList)))
                                    .flatMap(links -> persistLinksAndRowsAndColumns(roleIdList, links))
                                    .then(wipeRoles(targets)));
                });
    }

    private Mono<List<RoleWriteSupport.TargetRole>> loadTargetRoles(List<Long> roleIds) {
        return Flux.fromIterable(roleIds)
                .concatMap(id -> RoleWriteSupport.loadRole(sysRoleDomainRepository, id)
                        .switchIfEmpty(Mono.error(new IllegalArgumentException("role not found: " + id)))
                        .flatMap(domain -> {
                            if (domain.getRoleBasicInfo() == null) {
                                return Mono.error(new IllegalArgumentException("role not found: " + id));
                            }
                            return Mono.just(new RoleWriteSupport.TargetRole(id, domain));
                        }))
                .collectList();
    }

    private Mono<List<SysUserRoleDomain>> loadRoleLinks(List<Long> roleIds) {
        Set<Long> roleIdSet = new HashSet<>(roleIds);
        return RoleWriteSupport.safeList(writeLookupQuerySupport.userRolesByRoles(roleIds))
                .map(links -> links.stream()
                        .filter(Objects::nonNull)
                        .filter(link -> link.getRoleId() != null
                                && link.getRoleId().value() != null
                                && roleIdSet.contains(link.getRoleId().value()))
                        .toList());
    }

    private Mono<Void> persistLinksAndRowsAndColumns(List<Long> roleIdList, List<SysUserRoleDomain> links) {
        Mono<Void> linkOps = Flux.fromIterable(links)
                .concatMap(this::wipeLink)
                .then();
        return linkOps
                .then(permissionRowApplicationService.cascadeWipeByRoleIds(roleIdList))
                .then(permissionColumnRuleApplicationService.cascadeRemoveRoleIds(roleIdList));
    }

    private Mono<Void> wipeLink(SysUserRoleDomain link) {
        if (sysUserRoleDomainRepository == null) {
            return Mono.error(new IllegalStateException("User role event repository is unavailable"));
        }
        if (link.getUserRoleId() == null || link.getUserRoleId().value() == null) {
            return Mono.error(new IllegalStateException("User role link id is unavailable"));
        }
        return RoleWriteSupport.saveLinkAction(sysUserRoleDomainRepository, link,
                link.getUserRoleId().value(), ActionDomainEvent.WIPED);
    }

    private Mono<Void> wipeRoles(List<RoleWriteSupport.TargetRole> targets) {
        return Flux.fromIterable(targets)
                .concatMap(target -> RoleWriteSupport.saveRoleAction(
                        sysRoleDomainRepository, target.domain(), target.roleId(), ActionDomainEvent.WIPED))
                .then();
    }

    private <T> Mono<T> inTransaction(Supplier<Mono<T>> supplier) {
        if (transactionManager == null) {
            return supplier.get();
        }
        return TransactionalOperator.create(transactionManager).transactional(Mono.defer(supplier));
    }
}
