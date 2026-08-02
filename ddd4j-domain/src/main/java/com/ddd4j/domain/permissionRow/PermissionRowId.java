package com.ddd4j.domain.permissionRow;
import com.ddd4j.domain.AggregateRootId;

public record PermissionRowId(Long value) implements AggregateRootId<Long> {
}
