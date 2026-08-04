package com.ddd4j.domain.permissionColumn;
import com.ddd4j.domain.AggregateRootId;

public record PermissionColumnRuleId(Long value) implements AggregateRootId<Long> {
}
