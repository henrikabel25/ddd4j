package com.ddd4j.infrastructure.persistence;

import com.ddd4j.domain.event.EventTable;
import com.ddd4j.domain.user.SysUserRoleDomain;
import com.ddd4j.domain.user.SysUserRoleDomainRepository;
import com.ddd4j.domain.user.UserRoleId;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;
import reactor.core.publisher.Mono;


@Repository
@RequiredArgsConstructor
public class SysUserRoleDomainRepositoryImpl implements SysUserRoleDomainRepository {

    private static final String EVENT_TABLE = EventTable.SYS_USER_ROLE.eventTable();

    private final EventSourcedAggregateStore store;

    @Override
    public Mono<SysUserRoleDomain> load(UserRoleId aggregateRootId) {
        return store.load(EVENT_TABLE, aggregateRootId.value(), SysUserRoleDomain::new);
    }

    @Override
    public Mono<Long> save(SysUserRoleDomain aggregateRoot) {
        return store.save(EVENT_TABLE, aggregateRoot);
    }
}
