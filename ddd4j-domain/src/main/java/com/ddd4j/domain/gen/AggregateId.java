package com.ddd4j.domain.gen;

import com.ddd4j.domain.AggregateRootId;

public record AggregateId(Long value) implements AggregateRootId<Long> {
}
