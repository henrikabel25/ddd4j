package com.ddd4j.domain.role;

import com.ddd4j.domain.AbstractEventSourcingAggregateRoot;
import com.ddd4j.domain.role.event.SysRoleEvent;
import lombok.Data;
import lombok.EqualsAndHashCode;

@EqualsAndHashCode(callSuper = true)
@Data
public class SysRoleDomain extends AbstractEventSourcingAggregateRoot {

    private RoleId roleId;

    private RoleBasicInfo roleBasicInfo;

    private RoleExtendInfo roleExtendInfo;

    public void create() {}

    public void updateRole(RoleBasicInfo roleBasicInfo, RoleExtendInfo roleExtendInfo, Long deptId) {
        this.roleBasicInfo = roleBasicInfo;
        this.roleExtendInfo = roleExtendInfo;
        super.setDeptId(deptId);
    }

    public void delete() {
        super.setDeleteStatus(true);
    }

    public void restore() {
        super.setDeleteStatus(false);
    }

    public void apply(SysRoleEvent event) {
        this.roleId = new RoleId(event.getEntityId());
        this.roleBasicInfo = new RoleBasicInfo(event.getRoleName(), event.getRoleCode(),
                event.getRoleOwner() != null ? event.getRoleOwner() : false);
        this.roleExtendInfo = new RoleExtendInfo(event.getRoleDesc(), event.getRoleStatus());
        super.setDeptId(event.getDeptId());
        super.setDeleteStatus(event.getDeleteStatus() != null ? event.getDeleteStatus() : false);
    }
}
