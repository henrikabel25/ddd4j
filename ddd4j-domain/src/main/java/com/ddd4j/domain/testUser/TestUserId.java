package com.ddd4j.domain.testUser;
import com.ddd4j.domain.AggregateRootId;

public record TestUserId(Long value) implements AggregateRootId<Long> {
}
