package com.ddd4j.domain.util;

import com.ddd4j.domain.AbstractCommand;
import com.ddd4j.domain.AbstractEventSourcingAggregateRoot;
import com.ddd4j.domain.CommandProcessor;
import com.ddd4j.domain.CommandProcessorRegister;
import com.ddd4j.domain.DomainEvent;
import com.ddd4j.domain.event.EventSourcingException;

import java.util.List;

public final class DomainEventSupport {

    private DomainEventSupport() {
    }

    public static <T extends AbstractEventSourcingAggregateRoot, E extends AbstractCommand> List<DomainEvent> processAndApply(
            T domain, E command, CommandProcessor<T, E> fallback) {
        CommandProcessor<T, E> processor;
        try {
            processor = CommandProcessorRegister.mappingCommandProcessor(command);
        } catch (EventSourcingException ignored) {
            processor = fallback;
        }
        List<DomainEvent> events = processor.process(domain, command);
        for (DomainEvent event : events) {
            domain.apply(event);
        }
        return events;
    }
}
