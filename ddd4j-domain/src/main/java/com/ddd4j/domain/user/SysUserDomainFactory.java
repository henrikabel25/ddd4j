package com.ddd4j.domain.user;

public interface SysUserDomainFactory {

    SysUserDomain newInstance(Account account, ExtendInfo extendInfo,
                              Long deptId);
}
