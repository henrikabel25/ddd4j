package com.ddd4j.domain.user.event;

import com.ddd4j.domain.event.ActionDomainEvent;
import lombok.Data;
import lombok.EqualsAndHashCode;

@EqualsAndHashCode(callSuper = true)
@Data
public class SysUserRoleEvent extends ActionDomainEvent {

    private Long userId;

    private Long roleId;

    private Long deptId;

    private Boolean deleteStatus;
}
