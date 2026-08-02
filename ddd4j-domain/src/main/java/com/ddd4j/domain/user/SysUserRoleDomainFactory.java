package com.ddd4j.domain.user;

import com.ddd4j.domain.role.RoleId;

public interface SysUserRoleDomainFactory {

    SysUserRoleDomain newInstance(UserId userId, RoleId roleId, Long deptId);
}
