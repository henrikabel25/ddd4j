package com.ddd4j.domain.permissionRow.event;

import com.ddd4j.domain.event.ActionDomainEvent;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.util.List;

@EqualsAndHashCode(callSuper = true)
@Data
public class PermissionScopeEvent extends ActionDomainEvent {

    private Long roleId;

    private String targetClass;

    private List<Long> deptIds;

    private List<Long> deptTreeIds;

    private List<Long> postIds;

    private List<Long> userIds;

    private List<Long> roleIds;

    private Boolean deleteStatus;
}
