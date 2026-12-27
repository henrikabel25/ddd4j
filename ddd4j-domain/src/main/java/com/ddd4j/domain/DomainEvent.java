package com.ddd4j.domain;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public abstract class DomainEvent {

    private Long eventId;

    private Long entityId;

    private String eventType;

    private LocalDateTime eventTime;

    private Long sequenceNo;
}
