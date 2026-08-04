package com.ddd4j.infrastructure.persistence.event;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ddd4j.domain.event.DomainEvent;
import com.ddd4j.domain.event.EventSourcingException;
import com.ddd4j.domain.event.EventTypeMapping;
import com.ddd4j.domain.util.ErrorCode;

public class EventSourcingJson {

    private final ObjectMapper objectMapper;

    public EventSourcingJson(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper.copy();
        this.objectMapper.findAndRegisterModules();
    }
    public String toJson(Object object) {
        try {
            return objectMapper.writeValueAsString(object);
        } catch (JsonProcessingException e) {
            throw new EventSourcingException(ErrorCode.EVENT_JSON_SERIALIZE_FAILED,
                    object.getClass().getName());
        }
    }
    public <T> T toObject(String json, Class<T> clazz) {
        try {
            return objectMapper.readValue(json, clazz);
        } catch (JsonProcessingException e) {
            throw new EventSourcingException(ErrorCode.EVENT_JSON_DESERIALIZE_FAILED,
                    clazz.getName());
        }
    }
    public DomainEvent toDomainEvent(String eventType, String eventData) {
        Class<? extends DomainEvent> eventClass = EventTypeMapping.getEventTypeClass(eventType);
        if (eventClass == null) {
            throw new EventSourcingException(ErrorCode.EVENT_TYPE_NOT_REGISTERED, eventType);
        }
        return toObject(eventData, eventClass);
    }
}
