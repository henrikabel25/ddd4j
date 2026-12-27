package com.ddd4j.domain.role.event;

import com.ddd4j.domain.event.ActionDomainEvent;
import lombok.Data;
import lombok.EqualsAndHashCode;

@EqualsAndHashCode(callSuper = true)
@Data
public class SysRoleEvent extends ActionDomainEvent {

    private String roleName;

    private String roleCode;

    private String roleDesc;

    private Boolean roleStatus;

    private Boolean roleOwner;

    private Long deptId;

    private Boolean deleteStatus;
}
