package com.springddd.domain.permissionRow;
import com.springddd.domain.AggregateRootId;

public record PermissionRowId(Long value) implements AggregateRootId<Long> {
}
