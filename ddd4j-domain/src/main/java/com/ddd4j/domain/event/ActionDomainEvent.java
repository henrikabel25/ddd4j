package com.ddd4j.domain.event;

import com.ddd4j.domain.DomainEvent;
import lombok.Data;
import lombok.EqualsAndHashCode;

@EqualsAndHashCode(callSuper = true)
@Data
public abstract class ActionDomainEvent extends DomainEvent {

    public static final String CREATED = "CREATED";
    public static final String UPDATED = "UPDATED";
    public static final String DELETED = "DELETED";
    public static final String RESTORED = "RESTORED";
    public static final String WIPED = "WIPED";

    private String action;

    private Long requestId;
}
