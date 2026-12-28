package com.ddd4j.infrastructure.persistence.event;

import com.ddd4j.domain.event.EventSourcingException;
import com.ddd4j.domain.util.ErrorCode;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

public class EventSourcingJson {

    private final JsonMapper jsonMapper;

    public EventSourcingJson(JsonMapper jsonMapper) {
        this.jsonMapper = jsonMapper.rebuild().findAndAddModules().build();
    }
    public String toJson(Object object) {
        try {
            return jsonMapper.writeValueAsString(object);
        } catch (JacksonException e) {
            throw new EventSourcingException(ErrorCode.EVENT_JSON_SERIALIZE_FAILED,
                    object.getClass().getName());
        }
    }
    public <T> T toObject(String json, Class<T> clazz) {
        try {
            return jsonMapper.readValue(json, clazz);
        } catch (JacksonException e) {
            throw new EventSourcingException(ErrorCode.EVENT_JSON_DESERIALIZE_FAILED,
                    clazz.getName());
        }
    }
}
