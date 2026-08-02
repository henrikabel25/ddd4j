package com.ddd4j.domain.menu;

import com.ddd4j.domain.AggregateRootId;

public record MenuId(Long value) implements AggregateRootId<Long> {
}
