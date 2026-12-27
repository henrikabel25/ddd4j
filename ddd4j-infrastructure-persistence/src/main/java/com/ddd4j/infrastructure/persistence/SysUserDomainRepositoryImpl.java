package com.ddd4j.infrastructure.persistence;

import com.ddd4j.domain.event.EventTable;
import com.ddd4j.domain.user.SysUserDomain;
import com.ddd4j.domain.user.SysUserDomainRepository;
import com.ddd4j.domain.user.UserId;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;
import reactor.core.publisher.Mono;


@Repository
@RequiredArgsConstructor
public class SysUserDomainRepositoryImpl implements SysUserDomainRepository {

    private static final String EVENT_TABLE = EventTable.SYS_USER.eventTable();

    private final EventSourcedAggregateStore store;

    @Override
    public Mono<SysUserDomain> load(UserId aggregateRootId) {
        return store.load(EVENT_TABLE, aggregateRootId.value(), SysUserDomain::new);
    }

    @Override
    public Mono<Long> save(SysUserDomain aggregateRoot) {
        return store.save(EVENT_TABLE, aggregateRoot);
    }
}
