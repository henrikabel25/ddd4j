package com.ddd4j.infrastructure.persistence.utils;

import com.ddd4j.domain.DomainEvent;
import com.ddd4j.domain.EventTypeMapping;
import com.ddd4j.domain.event.EventSourcingException;
import com.ddd4j.domain.util.ErrorCode;
import com.ddd4j.infrastructure.persistence.entity.event.EventSourcingJson;

import java.time.LocalDateTime;
import java.util.function.Supplier;

public final class EventEntityConverter {

    private EventEntityConverter() {
    }

    public static DomainEvent toDomainEvent(EventEntity entity) {
        Class<? extends DomainEvent> eventType = EventTypeMapping.getEventTypeClass(entity.getEventType());
        if (eventType == null) {
            throw new EventSourcingException(ErrorCode.EVENT_TYPE_UNKNOWN, entity.getEventType());
        }
        DomainEvent domainEvent = EventSourcingJson.toObject(entity.getEventData(), eventType);
        domainEvent.setEventId(entity.getEventId());
        domainEvent.setEntityId(entity.getEntityId());
        domainEvent.setEventType(entity.getEventType());
        domainEvent.setEventTime(entity.getEventTime());
        domainEvent.setSequenceNo(entity.getSequenceNo());
        return domainEvent;
    }

    public static <T extends EventEntity> T toEventEntity(DomainEvent event, String username,
                                                          LocalDateTime now, Supplier<T> entitySupplier) {
        T entity = entitySupplier.get();
        entity.setEventId(event.getEventId());
        entity.setEntityId(event.getEntityId());
        entity.setEventType(event.getEventType());
        entity.setEventData(EventSourcingJson.toJson(event));
        entity.setEventTime(event.getEventTime() != null ? event.getEventTime() : now);
        entity.setSequenceNo(event.getSequenceNo());
        entity.setDeleteStatus(false);
        entity.setCreateBy(username);
        entity.setCreateTime(now);
        entity.setUpdateBy(username);
        entity.setUpdateTime(now);
        entity.setVersion(0);
        return entity;
    }
}
