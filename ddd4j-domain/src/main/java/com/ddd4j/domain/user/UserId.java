package com.ddd4j.domain.user;

import com.ddd4j.domain.AggregateRootId;

public record UserId(Long value) implements AggregateRootId<Long> {

}