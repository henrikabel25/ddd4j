package com.ddd4j.domain.gen;

import com.ddd4j.domain.AggregateRootId;

public record ColumnBindId(Long value) implements AggregateRootId<Long> {
}
