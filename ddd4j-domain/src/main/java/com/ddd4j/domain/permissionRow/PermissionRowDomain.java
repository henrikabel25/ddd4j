package com.ddd4j.domain.permissionRow;

import com.ddd4j.domain.AbstractDomainMask;
import lombok.Data;
import lombok.EqualsAndHashCode;

@EqualsAndHashCode(callSuper = true)
@Data
public class PermissionRowDomain extends AbstractDomainMask {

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
}
