package com.ddd4j.application.service.gen;

import com.ddd4j.domain.gen.GenColumnBindBasicInfo;
import com.ddd4j.domain.gen.GenColumnBindDomain;
import com.ddd4j.domain.gen.GenColumnBindDomainFactory;
import org.springframework.stereotype.Component;

@Component
public class GenColumnBindDomainFactoryImpl implements GenColumnBindDomainFactory {
    @Override
    public GenColumnBindDomain newInstance(GenColumnBindBasicInfo basicInfo) {
        GenColumnBindDomain genColumnBindDomain = new GenColumnBindDomain();
        genColumnBindDomain.setBasicInfo(basicInfo);
        genColumnBindDomain.setDeleteStatus(false);
        return genColumnBindDomain;
    }
}
