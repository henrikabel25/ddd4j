package com.ddd4j.domain.user;

import com.ddd4j.domain.AggregateRootId;

public record UserRoleId(Long value) implements AggregateRootId<Long> {
}
