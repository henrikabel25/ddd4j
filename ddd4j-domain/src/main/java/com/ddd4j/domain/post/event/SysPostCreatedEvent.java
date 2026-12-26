package com.ddd4j.domain.post.event;

import com.ddd4j.domain.DomainEvent;
import lombok.Data;
import lombok.EqualsAndHashCode;

@EqualsAndHashCode(callSuper = true)
@Data
public class SysPostCreated extends DomainEvent {

    private String postCode;

    private String postName;

    private Long parentId;

    private Integer sortOrder;

    private Boolean postStatus;

    private Boolean deleteStatus;
}
