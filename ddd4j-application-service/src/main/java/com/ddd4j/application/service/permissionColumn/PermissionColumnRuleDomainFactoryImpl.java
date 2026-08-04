package com.ddd4j.application.service.permissionColumn;

import com.ddd4j.domain.permissionColumn.*;
import org.springframework.stereotype.Component;

@Component
public class PermissionColumnRuleDomainFactoryImpl implements PermissionColumnRuleDomainFactory {

    @Override
    public PermissionColumnRuleDomain newInstance(PermissionColumnRuleBasicInfo permissionColumnRuleBasicInfo) {
        PermissionColumnRuleDomain domain = new PermissionColumnRuleDomain();
        domain.setPermissionColumnRuleBasicInfo(permissionColumnRuleBasicInfo);
        domain.setDeleteStatus(false);
        return domain;
    }
}
