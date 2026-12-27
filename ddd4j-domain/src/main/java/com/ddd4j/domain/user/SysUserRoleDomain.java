package com.ddd4j.domain.user;

import com.ddd4j.domain.AbstractEventSourcingAggregateRoot;
import com.ddd4j.domain.role.RoleId;
import com.ddd4j.domain.user.event.SysUserRoleEvent;
import lombok.Data;
import lombok.EqualsAndHashCode;

@EqualsAndHashCode(callSuper = true)
@Data
public class SysUserRoleDomain extends AbstractEventSourcingAggregateRoot {

    private UserRoleId userRoleId;

    private UserId userId;

    private RoleId roleId;

    public void create() {}

    public void update(UserId userId, RoleId roleId, Long deptId) {
        this.userId = userId;
        this.roleId = roleId;
        super.setDeptId(deptId);
    }

    public void delete() {
        super.setDeleteStatus(true);
    }

    public void apply(SysUserRoleEvent event) {
        this.userRoleId = new UserRoleId(event.getEntityId());
        this.userId = new UserId(event.getUserId());
        this.roleId = new RoleId(event.getRoleId());
        super.setDeptId(event.getDeptId());
        super.setDeleteStatus(event.getDeleteStatus() != null ? event.getDeleteStatus() : false);
    }
}
