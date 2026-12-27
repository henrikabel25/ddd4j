package com.ddd4j.domain;

public record EventId(Long value) implements AggregateRootId<Long> {
}
