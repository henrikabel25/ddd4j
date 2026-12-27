package com.ddd4j.domain.permissionColumn.event;

import com.ddd4j.domain.event.ActionDomainEvent;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.util.List;

@EqualsAndHashCode(callSuper = true)
@Data
public class PermissionColumnRuleEvent extends ActionDomainEvent {

    private Long menuId;

    private String targetClass;

    private String ruleAction;

    private List<Long> roleIds;

    private List<Long> deptIds;

    private List<Long> deptTreeIds;

    private List<Long> postIds;

    private List<Long> userIds;

    private List<String> excludedFields;

    private Boolean deleteStatus;
}
