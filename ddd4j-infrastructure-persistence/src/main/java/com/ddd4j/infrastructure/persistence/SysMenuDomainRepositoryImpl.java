package com.ddd4j.infrastructure.persistence;

import com.ddd4j.domain.event.EventTable;
import com.ddd4j.domain.menu.MenuId;
import com.ddd4j.domain.menu.SysMenuDomain;
import com.ddd4j.domain.menu.SysMenuDomainRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;
import reactor.core.publisher.Mono;


@Repository
@RequiredArgsConstructor
public class SysMenuDomainRepositoryImpl implements SysMenuDomainRepository {

    private static final String EVENT_TABLE = EventTable.SYS_MENU.eventTable();

    private final EventSourcedAggregateStore store;

    @Override
    public Mono<SysMenuDomain> load(MenuId aggregateRootId) {
        return store.load(EVENT_TABLE, aggregateRootId.value(), SysMenuDomain::new);
    }

    @Override
    public Mono<Long> save(SysMenuDomain aggregateRoot) {
        return store.save(EVENT_TABLE, aggregateRoot);
    }
}
