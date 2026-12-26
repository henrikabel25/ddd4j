package com.ddd4j.tool;

import com.ddd4j.domain.AbstractEventSourcingAggregateRoot;
import com.ddd4j.domain.datasource.DataSourceRoute;
import com.ddd4j.domain.dict.DictId;
import com.ddd4j.domain.dict.DictItemId;
import com.ddd4j.domain.dict.SysDictDomain;
import com.ddd4j.domain.dict.SysDictDomainRepository;
import com.ddd4j.domain.dict.SysDictItemDomain;
import com.ddd4j.domain.dict.SysDictItemDomainRepository;
import com.ddd4j.domain.event.EventTable;
import com.ddd4j.domain.menu.MenuId;
import com.ddd4j.domain.menu.SysMenuDomain;
import com.ddd4j.domain.menu.SysMenuDomainRepository;
import com.ddd4j.domain.permissionColumn.PermissionColumnRuleDomain;
import com.ddd4j.domain.permissionColumn.PermissionColumnRuleDomainRepository;
import com.ddd4j.domain.permissionColumn.PermissionColumnRuleId;
import com.ddd4j.domain.permissionRow.PermissionRowDomain;
import com.ddd4j.domain.permissionRow.PermissionRowDomainRepository;
import com.ddd4j.domain.permissionRow.PermissionRowId;
import com.ddd4j.domain.permissionRow.PermissionScopeDomain;
import com.ddd4j.domain.permissionRow.PermissionScopeDomainRepository;
import com.ddd4j.domain.permissionRow.PermissionScopeId;
import com.ddd4j.domain.post.EventSysPostDomainRepository;
import com.ddd4j.domain.post.PostId;
import com.ddd4j.domain.post.SysPostDomain;
import com.ddd4j.domain.role.RoleId;
import com.ddd4j.domain.role.SysRoleDomain;
import com.ddd4j.domain.role.SysRoleDomainRepository;
import com.ddd4j.domain.user.SysUserDomain;
import com.ddd4j.domain.user.SysUserDomainRepository;
import com.ddd4j.domain.user.SysUserPostDomain;
import com.ddd4j.domain.user.SysUserPostDomainRepository;
import com.ddd4j.domain.user.SysUserRoleDomain;
import com.ddd4j.domain.user.SysUserRoleDomainRepository;
import com.ddd4j.domain.user.UserId;
import com.ddd4j.domain.user.UserPostId;
import com.ddd4j.domain.user.UserRoleId;
import com.ddd4j.infrastructure.persistence.WriteLookupIndexStore;
import com.ddd4j.infrastructure.persistence.WriteLookupIndexSynchronizer;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.stereotype.Component;
import org.springframework.transaction.ReactiveTransactionManager;
import org.springframework.transaction.reactive.TransactionalOperator;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.List;
import java.util.Optional;
import java.util.function.Function;

@Slf4j
@Component
@ConditionalOnProperty(name = "ddd4j.write-lookup-backfill.enabled", havingValue = "true")
public class WriteLookupIndexBackfillRunner implements ApplicationRunner {

    private static final int PAGE_SIZE = 200;

    private final WriteLookupIndexStore indexStore;

    private final WriteLookupIndexSynchronizer synchronizer;

    private final ReactiveTransactionManager transactionManager;

    private final ConfigurableApplicationContext context;

    private final List<TableBinding> bindings;

    public WriteLookupIndexBackfillRunner(WriteLookupIndexStore indexStore,
                                          WriteLookupIndexSynchronizer synchronizer,
                                          ReactiveTransactionManager transactionManager,
                                          ConfigurableApplicationContext context,
                                          SysUserDomainRepository sysUserDomainRepository,
                                          SysRoleDomainRepository sysRoleDomainRepository,
                                          SysMenuDomainRepository sysMenuDomainRepository,
                                          EventSysPostDomainRepository eventSysPostDomainRepository,
                                          SysDictDomainRepository sysDictDomainRepository,
                                          SysDictItemDomainRepository sysDictItemDomainRepository,
                                          SysUserRoleDomainRepository sysUserRoleDomainRepository,
                                          SysUserPostDomainRepository sysUserPostDomainRepository,
                                          PermissionRowDomainRepository permissionRowDomainRepository,
                                          PermissionScopeDomainRepository permissionScopeDomainRepository,
                                          PermissionColumnRuleDomainRepository permissionColumnRuleDomainRepository) {
        this.indexStore = indexStore;
        this.synchronizer = synchronizer;
        this.transactionManager = transactionManager;
        this.context = context;
        this.bindings = List.of(
                new TableBinding(EventTable.SYS_USER.eventTable(), WriteLookupIndexSynchronizer.TYPE_SYS_USER,
                        id -> sysUserDomainRepository.load(new UserId(id))),
                new TableBinding(EventTable.SYS_ROLE.eventTable(), WriteLookupIndexSynchronizer.TYPE_SYS_ROLE,
                        id -> sysRoleDomainRepository.load(new RoleId(id))),
                new TableBinding(EventTable.SYS_MENU.eventTable(), WriteLookupIndexSynchronizer.TYPE_SYS_MENU,
                        id -> sysMenuDomainRepository.load(new MenuId(id))),
                new TableBinding(EventTable.SYS_POST.eventTable(), WriteLookupIndexSynchronizer.TYPE_SYS_POST,
                        id -> eventSysPostDomainRepository.load(new PostId(id))),
                new TableBinding(EventTable.SYS_DICT.eventTable(), WriteLookupIndexSynchronizer.TYPE_SYS_DICT,
                        id -> sysDictDomainRepository.load(new DictId(id))),
                new TableBinding(EventTable.SYS_DICT_ITEM.eventTable(), WriteLookupIndexSynchronizer.TYPE_SYS_DICT_ITEM,
                        id -> sysDictItemDomainRepository.load(new DictItemId(id))),
                new TableBinding(EventTable.SYS_USER_ROLE.eventTable(), WriteLookupIndexSynchronizer.TYPE_SYS_USER_ROLE,
                        id -> sysUserRoleDomainRepository.load(new UserRoleId(id))),
                new TableBinding(EventTable.SYS_USER_POST.eventTable(), WriteLookupIndexSynchronizer.TYPE_SYS_USER_POST,
                        id -> sysUserPostDomainRepository.load(new UserPostId(id))),
                new TableBinding(EventTable.PERMISSION_ROW.eventTable(), WriteLookupIndexSynchronizer.TYPE_PERMISSION_ROW,
                        id -> permissionRowDomainRepository.load(new PermissionRowId(id))),
                new TableBinding(EventTable.PERMISSION_SCOPE.eventTable(), WriteLookupIndexSynchronizer.TYPE_PERMISSION_SCOPE,
                        id -> permissionScopeDomainRepository.load(new PermissionScopeId(id))),
                new TableBinding(EventTable.PERMISSION_COLUMN.eventTable(), WriteLookupIndexSynchronizer.TYPE_PERMISSION_COLUMN,
                        id -> permissionColumnRuleDomainRepository.load(new PermissionColumnRuleId(id)))
        );
    }

    @Override
    public void run(ApplicationArguments args) {
        try {
            DataSourceRoute.write(backfillAll()).block();
            log.info("[WRITE-LOOKUP-BACKFILL] completed");
            int exitCode = SpringApplication.exit(context, () -> 0);
            System.exit(exitCode);
        } catch (RuntimeException ex) {
            log.error("[WRITE-LOOKUP-BACKFILL] failed: {}", ex.getMessage(), ex);
            int exitCode = SpringApplication.exit(context, () -> 1);
            System.exit(exitCode);
        }
    }

    private Mono<Void> backfillAll() {
        return Flux.fromIterable(bindings)
                .concatMap(this::backfillTable)
                .then();
    }

    private Mono<Void> backfillTable(TableBinding binding) {
        return backfillPage(binding, 0L, 0L)
                .doOnSuccess(total -> log.info("[WRITE-LOOKUP-BACKFILL] {} processed={}",
                        binding.entityType(), total))
                .then();
    }

    private Mono<Long> backfillPage(TableBinding binding, long lastId, long processed) {
        return indexStore.findEventEntityIdsAfter(binding.eventTable(), lastId, PAGE_SIZE)
                .collectList()
                .flatMap(ids -> {
                    if (ids.isEmpty()) {
                        return Mono.just(processed);
                    }
                    long nextLastId = ids.getLast();
                    TransactionalOperator operator = TransactionalOperator.create(transactionManager);
                    return Flux.fromIterable(ids)
                            .concatMap(id -> operator.transactional(syncEntity(binding, id)))
                            .then()
                            .then(Mono.defer(() -> backfillPage(binding, nextLastId,
                                    processed + ids.size())));
                });
    }

    private Mono<Void> syncEntity(TableBinding binding, Long entityId) {
        return binding.loader().apply(entityId)
                .map(Optional::of)
                .defaultIfEmpty(Optional.empty())
                .flatMap(optional -> {
                    if (optional.isEmpty()) {
                        return synchronizer.deleteEntity(binding.entityType(), entityId);
                    }
                    return synchronizer.replaceEntity(binding.entityType(), entityId, optional.get());
                });
    }

    private record TableBinding(String eventTable, String entityType,
                                Function<Long, Mono<? extends AbstractEventSourcingAggregateRoot>> loader) {
    }
}
