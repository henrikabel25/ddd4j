package com.ddd4j.domain;

import java.util.List;

public interface CommandProcessor<T extends AbstractDomainMask, E extends AbstractCommand> {

    List<DomainEvent> process(T domain, E command);
}
