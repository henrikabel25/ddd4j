package com.ddd4j.domain.dict;

import com.ddd4j.domain.AggregateRootId;

public record DictItemId(Long value) implements AggregateRootId<Long> {
}
