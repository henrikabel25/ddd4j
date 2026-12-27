package com.ddd4j.domain.dict.event;

import com.ddd4j.domain.DomainEvent;
import lombok.Data;
import lombok.EqualsAndHashCode;

@EqualsAndHashCode(callSuper = true)
@Data
public class SysDictItemUpdatedEvent extends DomainEvent {

    private String itemLabel;

    private Integer itemValue;

    private Integer sortOrder;

    private Boolean itemStatus;
}
