package com.ddd4j.infrastructure.persistence;

import com.ddd4j.domain.event.EventTable;
import com.ddd4j.domain.role.RoleId;
import com.ddd4j.domain.role.SysRoleDomain;
import com.ddd4j.domain.role.SysRoleDomainRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;
import reactor.core.publisher.Mono;


@Repository
@RequiredArgsConstructor
public class SysRoleDomainRepositoryImpl implements SysRoleDomainRepository {

    private static final String EVENT_TABLE = EventTable.SYS_ROLE.eventTable();

    private final EventSourcedAggregateStore store;

    @Override
    public Mono<SysRoleDomain> load(RoleId aggregateRootId) {
        return store.load(EVENT_TABLE, aggregateRootId.value(), SysRoleDomain::new);
    }

    @Override
    public Mono<Long> save(SysRoleDomain aggregateRoot) {
        return store.save(EVENT_TABLE, aggregateRoot);
    }
}
