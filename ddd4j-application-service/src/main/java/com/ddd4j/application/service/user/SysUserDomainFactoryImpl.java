package com.ddd4j.application.service.user;

import com.ddd4j.domain.dept.exception.DeptIdNullException;
import com.ddd4j.domain.user.Account;
import com.ddd4j.domain.user.ExtendInfo;
import com.ddd4j.domain.user.SysUserDomain;
import com.ddd4j.domain.user.SysUserDomainFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.ObjectUtils;

@Component
public class SysUserDomainFactoryImpl implements SysUserDomainFactory {

    @Override
    public SysUserDomain newInstance(Account account, ExtendInfo extendInfo, Long deptId) {
        if (ObjectUtils.isEmpty(deptId)) {
            throw new DeptIdNullException();
        }
        SysUserDomain sysUserDomain = new SysUserDomain();
        sysUserDomain.setAccount(account);
        sysUserDomain.setExtendInfo(extendInfo);

        sysUserDomain.setDeptId(deptId);
        sysUserDomain.setDeleteStatus(false);
        return sysUserDomain;
    }
}
