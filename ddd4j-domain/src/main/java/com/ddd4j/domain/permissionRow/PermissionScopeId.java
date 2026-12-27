package com.ddd4j.domain.permissionRow;

import com.ddd4j.domain.AggregateRootId;

public record PermissionScopeId(Long value) implements AggregateRootId<Long> {
}
