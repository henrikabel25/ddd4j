package com.ddd4j.domain.permissionRow;

import com.ddd4j.domain.AbstractEventSourcingAggregateRoot;
import com.ddd4j.domain.permissionRow.event.PermissionRowEvent;
import lombok.Data;
import lombok.EqualsAndHashCode;

@EqualsAndHashCode(callSuper = true)
@Data
public class PermissionRowDomain extends AbstractEventSourcingAggregateRoot {

    private PermissionRowId permissionRowId;

    private PermissionRowBasicInfo permissionRowBasicInfo;

    public void create() {}

    public void update(PermissionRowBasicInfo permissionRowBasicInfo) {
        this.permissionRowBasicInfo = permissionRowBasicInfo;
    }

    public void delete() {
        super.setDeleteStatus(true);
    }

    public void restore() {
        super.setDeleteStatus(false);
    }

    public void apply(PermissionRowEvent event) {
        this.permissionRowId = new PermissionRowId(event.getEntityId());
        this.permissionRowBasicInfo = new PermissionRowBasicInfo(event.getRoleId(), event.getMenuId(),
                event.getDeptIds(), event.getDeptTreeIds(), event.getPostIds(), event.getUserIds());
        super.setDeleteStatus(event.getDeleteStatus() != null ? event.getDeleteStatus() : false);
    }
}
