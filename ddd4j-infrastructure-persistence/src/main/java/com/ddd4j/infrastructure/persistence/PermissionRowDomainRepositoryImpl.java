package com.ddd4j.infrastructure.persistence;

import com.ddd4j.domain.event.EventTable;
import com.ddd4j.domain.permissionRow.PermissionRowDomain;
import com.ddd4j.domain.permissionRow.PermissionRowDomainRepository;
import com.ddd4j.domain.permissionRow.PermissionRowId;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;
import reactor.core.publisher.Mono;


@Repository
@RequiredArgsConstructor
public class PermissionRowDomainRepositoryImpl implements PermissionRowDomainRepository {

    private static final String EVENT_TABLE = EventTable.PERMISSION_ROW.eventTable();

    private final EventSourcedAggregateStore store;

    @Override
    public Mono<PermissionRowDomain> load(PermissionRowId permissionRowId) {
        return store.load(EVENT_TABLE, permissionRowId.value(), PermissionRowDomain::new);
    }

    @Override
    public Mono<Long> save(PermissionRowDomain aggregateRoot) {
        return store.save(EVENT_TABLE, aggregateRoot);
    }
}
