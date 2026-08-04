package com.ddd4j.application.service.user;

import com.ddd4j.domain.role.RoleId;
import com.ddd4j.domain.user.SysUserRoleDomain;
import com.ddd4j.domain.user.SysUserRoleDomainFactory;
import com.ddd4j.domain.user.UserId;
import org.springframework.stereotype.Component;

@Component
public class SysUserRoleDomainFactoryImpl implements SysUserRoleDomainFactory {

    @Override
    public SysUserRoleDomain newInstance(UserId userId, RoleId roleId, Long deptId) {
        SysUserRoleDomain sysUserRoleDomain = new SysUserRoleDomain();
        sysUserRoleDomain.setUserId(userId);
        sysUserRoleDomain.setRoleId(roleId);

        sysUserRoleDomain.setDeptId(deptId);
        sysUserRoleDomain.setDeleteStatus(false);
        return sysUserRoleDomain;
    }
}
