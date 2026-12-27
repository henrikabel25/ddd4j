package com.ddd4j.infrastructure.persistence;

import com.ddd4j.domain.event.EventTable;
import com.ddd4j.domain.permissionRow.PermissionScopeDomain;
import com.ddd4j.domain.permissionRow.PermissionScopeDomainRepository;
import com.ddd4j.domain.permissionRow.PermissionScopeId;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;
import reactor.core.publisher.Mono;


@Repository
@RequiredArgsConstructor
public class PermissionScopeDomainRepositoryImpl implements PermissionScopeDomainRepository {

    private static final String EVENT_TABLE = EventTable.PERMISSION_SCOPE.eventTable();

    private final EventSourcedAggregateStore store;

    @Override
    public Mono<PermissionScopeDomain> load(PermissionScopeId aggregateRootId) {
        return store.load(EVENT_TABLE, aggregateRootId.value(), PermissionScopeDomain::new);
    }

    @Override
    public Mono<Long> save(PermissionScopeDomain aggregateRoot) {
        return store.save(EVENT_TABLE, aggregateRoot);
    }
}
