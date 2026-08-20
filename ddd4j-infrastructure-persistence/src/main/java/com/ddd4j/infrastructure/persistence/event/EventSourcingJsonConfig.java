package com.ddd4j.infrastructure.persistence.event;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class EventSourcingJsonConfig {

    @Bean
    public EventSourcingJson eventSourcingJson(ObjectMapper objectMapper) {
        return new EventSourcingJson(objectMapper);
    }
}
