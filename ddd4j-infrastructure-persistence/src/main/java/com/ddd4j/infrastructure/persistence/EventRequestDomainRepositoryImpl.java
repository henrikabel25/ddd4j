package com.ddd4j.infrastructure.persistence;

import com.ddd4j.domain.DomainEvent;
import com.ddd4j.domain.auth.ReactiveSecurityUtils;
import com.ddd4j.domain.event.EventSourcingException;
import com.ddd4j.domain.event.EventTable;
import com.ddd4j.domain.event.RecordStore;
import com.ddd4j.domain.request.RequestId;
import com.ddd4j.domain.request.RequestIdDomain;
import com.ddd4j.domain.request.RequestIdDomainRepository;
import com.ddd4j.domain.util.ErrorCode;
import com.ddd4j.infrastructure.persistence.entity.event.EventRequestEntity;
import com.ddd4j.infrastructure.persistence.r2dbc.event.EventRequestRepository;
import com.ddd4j.infrastructure.persistence.utils.EventEntityConverter;
import lombok.RequiredArgsConstructor;
import org.springframework.data.r2dbc.core.R2dbcEntityTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.time.LocalDateTime;
import java.util.List;

@Repository
@RequiredArgsConstructor
public class EventRequestDomainRepositoryImpl implements RequestIdDomainRepository {

    private final EventRequestRepository eventRequestRepository;

    private final R2dbcEntityTemplate r2dbcEntityTemplate;

    private final RecordStore recordStore;

    @Override
    public Mono<RequestIdDomain> load(RequestId aggregateRootId) {
        return eventRequestRepository.findByEntityIdOrderBySequenceNoAsc(aggregateRootId.value())
                .collectList()
                .flatMap(entities -> {
                    if (entities.isEmpty()) {
                        return Mono.empty();
                    }
                    try {
                        List<DomainEvent> events = entities.stream().map(EventEntityConverter::toDomainEvent).toList();
                        RequestIdDomain domain = new RequestIdDomain();
                        domain.rebuild(events);
                        return Mono.just(domain);
                    } catch (RuntimeException e) {
                        return Mono.error(e);
                    }
                });
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Mono<Long> save(RequestIdDomain aggregateRoot) {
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
                    List<EventRequestEntity> eventEntities = domainEvents.stream()
                            .map(event -> EventEntityConverter.toEventEntity(
                                    event, username, now, EventRequestEntity::new))
                            .toList();
                    Mono<Void> saveEvents = Flux.fromIterable(eventEntities)
                            .concatMap(r2dbcEntityTemplate::insert)
                            .then();
                    Mono<Void> saveRecords = Flux.fromIterable(eventEntities)
                            .concatMap(entity -> recordStore.append(
                                    EventTable.REQUEST_ID.eventTable(), entity.getEventId()))
                            .then();
                    return saveEvents
                            .then(saveRecords)
                            .then(Mono.fromRunnable(aggregateRoot::clearDomainEvents))
                            .thenReturn(entityId);
                });
    }
}
