package com.ddd4j.infrastructure.persistence;

import com.ddd4j.domain.AbstractEventSourcingAggregateRoot;
import com.ddd4j.domain.DomainEvent;
import com.ddd4j.domain.auth.ReactiveSecurityUtils;
import com.ddd4j.domain.event.ActionDomainEvent;
import com.ddd4j.domain.event.EventPublisher;
import com.ddd4j.domain.event.EventSourcingException;
import com.ddd4j.domain.util.ErrorCode;
import com.ddd4j.infrastructure.persistence.entity.event.StoredEventEntity;
import com.ddd4j.infrastructure.persistence.event.GenericEventStore;
import com.ddd4j.infrastructure.persistence.utils.EventEntityConverter;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;

import java.time.LocalDateTime;
import java.util.List;
import java.util.function.Supplier;

@Component
@RequiredArgsConstructor
public class EventSourcedAggregateStore {

    private final GenericEventStore eventStore;

    @Autowired(required = false)
    private EventPublisher eventPublisher;

    @Autowired(required = false)
    private WriteLookupIndexSynchronizer writeLookupIndexSynchronizer;

    public Mono<Long> save(String eventTable, AbstractEventSourcingAggregateRoot aggregateRoot) {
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
                    List<StoredEventEntity> eventEntities = domainEvents.stream()
                            .map(event -> EventEntityConverter.toEventEntity(
                                    event, username, now, StoredEventEntity::new))
                            .toList();
                    Mono<Void> indexSync = writeLookupIndexSynchronizer == null
                            ? Mono.empty()
                            : writeLookupIndexSynchronizer.synchronize(eventTable, aggregateRoot, domainEvents);
                    return eventStore.append(eventTable, eventEntities, indexSync)
                            .then(Mono.fromRunnable(aggregateRoot::clearDomainEvents))
                            .thenReturn(entityId);
                });
    }

    public <T extends AbstractEventSourcingAggregateRoot> Mono<T> load(String eventTable, Long entityId,
                                                                       Supplier<T> supplier) {
        return eventStore.findByEntityId(eventTable, entityId)
                .collectList()
                .flatMap(entities -> {
                    try {
                        T domain = rebuild(entities, supplier);
                        return domain == null ? Mono.empty() : Mono.just(domain);
                    } catch (RuntimeException e) {
                        return Mono.error(e);
                    }
                });
    }

    private <T extends AbstractEventSourcingAggregateRoot> T rebuild(List<StoredEventEntity> entities,
                                                                     Supplier<T> supplier) {
        if (entities == null || entities.isEmpty()) {
            return null;
        }
        List<DomainEvent> events = entities.stream().map(EventEntityConverter::toDomainEvent).toList();
        DomainEvent lastEvent = events.getLast();
        if (lastEvent instanceof ActionDomainEvent actionEvent
                && ActionDomainEvent.WIPED.equals(actionEvent.getAction())) {
            return null;
        }
        StoredEventEntity first = entities.getFirst();
        StoredEventEntity last = entities.getLast();
        T domain = supplier.get();
        int storedVersion = last.getVersion() == null ? 0 : last.getVersion();
        int derivedVersion = Math.max(0, entities.size() - 1);
        domain.setVersion(Math.max(storedVersion, derivedVersion));
        domain.setCreateBy(first.getCreateBy());
        domain.setCreateTime(first.getCreateTime());
        domain.setUpdateBy(last.getUpdateBy() != null ? last.getUpdateBy() : last.getCreateBy());
        domain.setUpdateTime(last.getEventTime() != null ? last.getEventTime() : last.getUpdateTime());
        domain.rebuild(events);
        return domain;
    }
}
