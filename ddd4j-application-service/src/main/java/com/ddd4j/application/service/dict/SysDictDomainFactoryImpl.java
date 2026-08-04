package com.ddd4j.application.service.dict;

import com.ddd4j.domain.dict.DictBasicInfo;
import com.ddd4j.domain.dict.DictExtendInfo;
import com.ddd4j.domain.dict.SysDictDomain;
import com.ddd4j.domain.dict.SysDictDomainFactory;
import org.springframework.stereotype.Component;

@Component
public class SysDictDomainFactoryImpl implements SysDictDomainFactory {
    @Override
    public SysDictDomain newInstance(DictBasicInfo dictBasicInfo, DictExtendInfo dictExtendInfo) {
        SysDictDomain sysDictDomain = new SysDictDomain();
        sysDictDomain.setDictBasicInfo(dictBasicInfo);
        sysDictDomain.setDictExtendInfo(dictExtendInfo);

        sysDictDomain.setDeleteStatus(false);
        return sysDictDomain;
    }
}
