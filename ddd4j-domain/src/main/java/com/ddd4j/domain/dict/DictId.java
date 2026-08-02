package com.ddd4j.domain.dict;

import com.ddd4j.domain.AggregateRootId;

public record DictId(Long value) implements AggregateRootId<Long> {
}
