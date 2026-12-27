package com.ddd4j.infrastructure.persistence;

import com.ddd4j.domain.event.EventTable;
import com.ddd4j.domain.user.SysUserPostDomain;
import com.ddd4j.domain.user.SysUserPostDomainRepository;
import com.ddd4j.domain.user.UserPostId;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;
import reactor.core.publisher.Mono;


@Repository
@RequiredArgsConstructor
public class SysUserPostDomainRepositoryImpl implements SysUserPostDomainRepository {

    private static final String EVENT_TABLE = EventTable.SYS_USER_POST.eventTable();

    private final EventSourcedAggregateStore store;

    @Override
    public Mono<SysUserPostDomain> load(UserPostId aggregateRootId) {
        return store.load(EVENT_TABLE, aggregateRootId.value(), SysUserPostDomain::new);
    }

    @Override
    public Mono<Long> save(SysUserPostDomain aggregateRoot) {
        return store.save(EVENT_TABLE, aggregateRoot);
    }
}
