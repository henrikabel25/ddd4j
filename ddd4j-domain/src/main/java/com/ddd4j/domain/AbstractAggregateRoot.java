package com.ddd4j.domain;

import java.util.ArrayList;
import java.util.List;

public abstract class AbstractAggregateRoot extends AbstractDomainMask {

    private final List<DomainEvent> domainEvents = new ArrayList<>();

    public List<DomainEvent> getDomainEvents() {
        return domainEvents;
    }

    protected final void registerDomainEvents(DomainEvent event) {
        this.domainEvents.add(event);
    }

    public final void clearDomainEvents() {
        this.domainEvents.clear();
    }
}
