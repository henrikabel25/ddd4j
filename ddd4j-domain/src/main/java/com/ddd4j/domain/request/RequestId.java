package com.ddd4j.domain.request;

import com.ddd4j.domain.AggregateRootId;

public record RequestId(Long value) implements AggregateRootId<Long> {
}
