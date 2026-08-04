package com.ddd4j.domain.permissionColumn;

import com.ddd4j.domain.AbstractDomainMask;
import lombok.Data;
import lombok.EqualsAndHashCode;

@EqualsAndHashCode(callSuper = true)
@Data
public class PermissionColumnRuleDomain extends AbstractDomainMask {

    private PermissionColumnRuleId permissionColumnRuleId;

    private PermissionColumnRuleBasicInfo permissionColumnRuleBasicInfo;

    public void create() {}

    public void update(PermissionColumnRuleBasicInfo permissionColumnRuleBasicInfo) {
        this.permissionColumnRuleBasicInfo = permissionColumnRuleBasicInfo;
    }

    public void delete() {
        super.setDeleteStatus(true);
    }

    public void restore() {
        super.setDeleteStatus(false);
    }
}
