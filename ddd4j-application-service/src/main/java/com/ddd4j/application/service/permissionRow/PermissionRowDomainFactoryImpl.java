package com.ddd4j.application.service.permissionRow;

import com.ddd4j.domain.permissionRow.PermissionRowBasicInfo;
import com.ddd4j.domain.permissionRow.PermissionRowDomain;
import com.ddd4j.domain.permissionRow.PermissionRowDomainFactory;
import org.springframework.stereotype.Component;

@Component
public class PermissionRowDomainFactoryImpl implements PermissionRowDomainFactory {

    @Override
    public PermissionRowDomain newInstance(PermissionRowBasicInfo permissionRowBasicInfo) {
        PermissionRowDomain domain = new PermissionRowDomain();
        domain.setPermissionRowBasicInfo(permissionRowBasicInfo);
        domain.setDeleteStatus(false);
        return domain;
    }
}
