package com.ddd4j.domain.request.event;

import com.ddd4j.domain.DomainEvent;
import lombok.Data;
import lombok.EqualsAndHashCode;

@EqualsAndHashCode(callSuper = true)
@Data
public class RequestIdRepeatedEvent extends DomainEvent {

    private String attemptedApi;

    private Long repeatCount;
}
