package com.ddd4j.domain.dept;

import com.ddd4j.domain.AggregateRootId;

public record DeptId(Long value) implements AggregateRootId<Long> {
}
