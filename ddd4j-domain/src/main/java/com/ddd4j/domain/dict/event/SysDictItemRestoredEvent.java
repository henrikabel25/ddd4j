package com.ddd4j.domain.dict.event;

import com.ddd4j.domain.DomainEvent;
import lombok.Data;
import lombok.EqualsAndHashCode;

@EqualsAndHashCode(callSuper = true)
@Data
public class SysDictItemRestoredEvent extends DomainEvent {
}
