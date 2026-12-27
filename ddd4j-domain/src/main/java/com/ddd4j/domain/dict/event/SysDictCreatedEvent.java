package com.ddd4j.domain.dict.event;

import com.ddd4j.domain.DomainEvent;
import lombok.Data;
import lombok.EqualsAndHashCode;

@EqualsAndHashCode(callSuper = true)
@Data
public class SysDictCreatedEvent extends DomainEvent {

    private Long requestId;

    private String dictName;

    private String dictCode;

    private Integer sortOrder;

    private Boolean dictStatus;

    private Boolean deleteStatus;
}
