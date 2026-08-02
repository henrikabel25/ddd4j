package com.ddd4j.domain.post;

import com.ddd4j.domain.AggregateRootId;

public record PostId(Long value) implements AggregateRootId<Long> {
}
