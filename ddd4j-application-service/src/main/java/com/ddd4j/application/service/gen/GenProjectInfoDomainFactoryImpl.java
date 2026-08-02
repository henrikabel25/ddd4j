package com.ddd4j.application.service.gen;

import com.ddd4j.domain.gen.GenProjectInfoDomain;
import com.ddd4j.domain.gen.GenProjectInfoDomainFactory;
import com.ddd4j.domain.gen.GenProjectInfoExtendInfo;
import com.ddd4j.domain.gen.ProjectInfo;
import org.springframework.stereotype.Component;

@Component
public class GenProjectInfoDomainFactoryImpl implements GenProjectInfoDomainFactory {
    @Override
    public GenProjectInfoDomain newInstance(ProjectInfo projectInfo, GenProjectInfoExtendInfo extendInfo) {
        GenProjectInfoDomain domain = new GenProjectInfoDomain();
        domain.setProjectInfo(projectInfo);
        domain.setExtendInfo(extendInfo);
        domain.setDeleteStatus(false);
        return domain;
    }
}
