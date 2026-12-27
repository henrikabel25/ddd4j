package com.ddd4j.infrastructure.persistence;

import com.ddd4j.domain.event.EventTable;
import com.ddd4j.domain.permissionColumn.PermissionColumnRuleDomain;
import com.ddd4j.domain.permissionColumn.PermissionColumnRuleDomainRepository;
import com.ddd4j.domain.permissionColumn.PermissionColumnRuleId;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;
import reactor.core.publisher.Mono;


@Repository
@RequiredArgsConstructor
public class PermissionColumnRuleDomainRepositoryImpl implements PermissionColumnRuleDomainRepository {

    private static final String EVENT_TABLE = EventTable.PERMISSION_COLUMN.eventTable();

    private final EventSourcedAggregateStore store;

    @Override
    public Mono<PermissionColumnRuleDomain> load(PermissionColumnRuleId permissionColumnRuleId) {
        return store.load(EVENT_TABLE, permissionColumnRuleId.value(), PermissionColumnRuleDomain::new);
    }

    @Override
    public Mono<Long> save(PermissionColumnRuleDomain aggregateRoot) {
        return store.save(EVENT_TABLE, aggregateRoot);
    }
}
