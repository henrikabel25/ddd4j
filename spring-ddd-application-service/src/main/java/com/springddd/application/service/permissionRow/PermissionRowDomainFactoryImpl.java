package com.springddd.application.service.permissionRow;

import com.springddd.domain.permissionRow.PermissionRowBasicInfo;
import com.springddd.domain.permissionRow.PermissionRowDomain;
import com.springddd.domain.permissionRow.PermissionRowDomainFactory;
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
