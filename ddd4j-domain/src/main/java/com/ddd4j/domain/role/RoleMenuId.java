package com.ddd4j.domain.role;

import com.ddd4j.domain.AggregateRootId;

public record RoleMenuId(Long value) implements AggregateRootId<Long> {
}
