package com.ddd4j.domain.user.event;

import com.ddd4j.domain.event.ActionDomainEvent;
import lombok.Data;
import lombok.EqualsAndHashCode;

@EqualsAndHashCode(callSuper = true)
@Data
public class SysUserPostEvent extends ActionDomainEvent {

    private Long userId;

    private Long postId;

    private Boolean deleteStatus;
}
