package com.ddd4j.infrastructure.persistence;

import com.ddd4j.domain.DomainEvent;
import com.ddd4j.domain.auth.ReactiveSecurityUtils;
import com.ddd4j.domain.dict.DictId;
import com.ddd4j.domain.dict.SysDictDomain;
import com.ddd4j.domain.dict.SysDictDomainFactory;
import com.ddd4j.domain.dict.SysDictDomainRepository;
import com.ddd4j.domain.dict.event.SysDictWipedEvent;
import com.ddd4j.domain.event.EventSourcingException;
import com.ddd4j.domain.event.EventTable;
import com.ddd4j.domain.event.RecordStore;
import com.ddd4j.domain.util.ErrorCode;
import com.ddd4j.infrastructure.persistence.entity.event.EventSysDictEntity;
import com.ddd4j.infrastructure.persistence.r2dbc.event.EventSysDictRepository;
import com.ddd4j.infrastructure.persistence.utils.EventEntityConverter;
import lombok.RequiredArgsConstructor;
import org.springframework.data.r2dbc.core.R2dbcEntityTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.time.LocalDateTime;
import java.util.List;

@Repository
@RequiredArgsConstructor
public class SysDictDomainRepositoryImpl implements SysDictDomainRepository {

    @Autowired(required = false)
    private WriteLookupIndexSynchronizer writeLookupIndexSynchronizer;


    private final EventSysDictRepository eventSysDictRepository;

    private final R2dbcEntityTemplate r2dbcEntityTemplate;

    private final RecordStore recordStore;

    private final SysDictDomainFactory sysDictDomainFactory;

    @Override
    public Mono<SysDictDomain> load(DictId aggregateRootId) {
        return eventSysDictRepository.findByEntityIdOrderBySequenceNoAsc(aggregateRootId.value())
                .collectList()
                .flatMap(entities -> {
                    try {
                        SysDictDomain domain = rebuild(entities);
                        return domain == null ? Mono.empty() : Mono.just(domain);
                    } catch (RuntimeException e) {
                        return Mono.error(e);
                    }
                });
    }

    private SysDictDomain rebuild(List<EventSysDictEntity> entities) {
        if (entities == null || entities.isEmpty()) {
            return null;
        }
        List<DomainEvent> events = entities.stream().map(EventEntityConverter::toDomainEvent).toList();
        if (events.getLast() instanceof SysDictWipedEvent) {
            return null;
        }
        EventSysDictEntity first = entities.getFirst();
        EventSysDictEntity last = entities.getLast();
        SysDictDomain domain = sysDictDomainFactory.newInstance();
        domain.setDictId(new DictId(first.getEntityId()));
        domain.setVersion(last.getVersion());
        domain.setCreateBy(first.getCreateBy());
        domain.setCreateTime(first.getCreateTime());
        domain.setUpdateBy(last.getCreateBy());
        domain.setUpdateTime(last.getEventTime() != null ? last.getEventTime() : last.getUpdateTime());
        domain.rebuild(events);
        return domain;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Mono<Long> save(SysDictDomain aggregateRoot) {
        List<DomainEvent> domainEvents = aggregateRoot.getDomainEvents();
        if (domainEvents.isEmpty()) {
            return Mono.error(new EventSourcingException(ErrorCode.EVENT_EMPTY));
        }
        Long entityId = domainEvents.getFirst().getEntityId();
        if (entityId == null) {
            return Mono.error(new EventSourcingException(ErrorCode.EVENT_EMPTY));
        }
        return ReactiveSecurityUtils.getCurrentUsername()
                .flatMap(username -> {
                    LocalDateTime now = LocalDateTime.now();
                    List<EventSysDictEntity> eventEntities = domainEvents.stream()
                            .map(event -> EventEntityConverter.toEventEntity(
                                    event, username, now, EventSysDictEntity::new))
                            .toList();
                    Mono<Void> saveEvents = Flux.fromIterable(eventEntities)
                            .concatMap(r2dbcEntityTemplate::insert)
                            .then();
                    Mono<Void> saveRecords = Flux.fromIterable(eventEntities)
                            .concatMap(entity -> recordStore.append(
                                    EventTable.SYS_DICT.eventTable(), entity.getEventId()))
                            .then();
                    Mono<Void> indexSync = writeLookupIndexSynchronizer == null
                            ? Mono.empty()
                            : writeLookupIndexSynchronizer.synchronize(EventTable.SYS_DICT.eventTable(), aggregateRoot, domainEvents);
                    return saveEvents
                            .then(saveRecords)
                            .then(indexSync)
                            .then(Mono.fromRunnable(aggregateRoot::clearDomainEvents))
                            .thenReturn(entityId);
                });
    }
}
