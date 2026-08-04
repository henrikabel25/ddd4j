package com.ddd4j.application.service.user;

import com.ddd4j.domain.user.*;
import org.springframework.stereotype.Component;

@Component
public class SysUserPostDomainFactoryImpl implements SysUserPostDomainFactory {

    @Override
    public SysUserPostDomain newInstance(UserPostInfo info) {
        SysUserPostDomain domain = new SysUserPostDomain();

        domain.setUserPostInfo(info);

        domain.setDeleteStatus(false);
        return domain;
    }
}
