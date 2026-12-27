package com.ddd4j.domain.permissionRow;

import com.ddd4j.domain.AbstractEventSourcingAggregateRoot;
import com.ddd4j.domain.permissionRow.event.PermissionScopeEvent;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.util.List;

@EqualsAndHashCode(callSuper = true)
@Data
public class PermissionScopeDomain extends AbstractEventSourcingAggregateRoot {

    private PermissionScopeId permissionScopeId;

    private Long roleId;

    private String targetClass;

    private List<Long> deptIds;

    private List<Long> deptTreeIds;

    private List<Long> postIds;

    private List<Long> userIds;

    private List<Long> roleIds;

    public void apply(PermissionScopeEvent event) {
        this.permissionScopeId = new PermissionScopeId(event.getEntityId());
        this.roleId = event.getRoleId();
        this.targetClass = event.getTargetClass();
        this.deptIds = event.getDeptIds() == null ? List.of() : List.copyOf(event.getDeptIds());
        this.deptTreeIds = event.getDeptTreeIds() == null ? List.of() : List.copyOf(event.getDeptTreeIds());
        this.postIds = event.getPostIds() == null ? List.of() : List.copyOf(event.getPostIds());
        this.userIds = event.getUserIds() == null ? List.of() : List.copyOf(event.getUserIds());
        this.roleIds = event.getRoleIds() == null ? List.of() : List.copyOf(event.getRoleIds());
        super.setDeleteStatus(event.getDeleteStatus() != null ? event.getDeleteStatus() : false);
    }
}
