package com.ddd4j.infrastructure.persistence.event;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.databind.json.JsonMapper;

@Configuration
public class EventSourcingJsonConfig {

    @Bean
    public EventSourcingJson eventSourcingJson(JsonMapper jsonMapper) {
        return new EventSourcingJson(jsonMapper);
    }
}
