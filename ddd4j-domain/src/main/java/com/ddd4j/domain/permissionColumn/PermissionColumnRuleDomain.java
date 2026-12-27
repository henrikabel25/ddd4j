package com.ddd4j.domain.permissionColumn;

import com.ddd4j.domain.AbstractEventSourcingAggregateRoot;
import com.ddd4j.domain.permissionColumn.event.PermissionColumnRuleEvent;
import lombok.Data;
import lombok.EqualsAndHashCode;

@EqualsAndHashCode(callSuper = true)
@Data
public class PermissionColumnRuleDomain extends AbstractEventSourcingAggregateRoot {

    private PermissionColumnRuleId permissionColumnRuleId;

    private Long menuId;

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

    public void apply(PermissionColumnRuleEvent event) {
        this.permissionColumnRuleId = new PermissionColumnRuleId(event.getEntityId());
        this.menuId = event.getMenuId();
        this.permissionColumnRuleBasicInfo = PermissionColumnRuleBasicInfo.of(event.getTargetClass(),
                event.getRuleAction(), event.getRoleIds(), event.getDeptIds(), event.getDeptTreeIds(),
                event.getPostIds(), event.getUserIds(), event.getExcludedFields());
        super.setDeleteStatus(event.getDeleteStatus() != null ? event.getDeleteStatus() : false);
    }
}
