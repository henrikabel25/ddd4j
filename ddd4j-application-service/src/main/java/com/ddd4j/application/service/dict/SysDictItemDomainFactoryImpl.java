package com.ddd4j.application.service.dict;

import com.ddd4j.domain.dict.SysDictItemDomain;
import com.ddd4j.domain.dict.SysDictItemDomainFactory;
import org.springframework.stereotype.Component;

@Component
public class SysDictItemDomainFactoryImpl implements SysDictItemDomainFactory {

    @Override
    public SysDictItemDomain newInstance() {
        return new SysDictItemDomain();
    }
}
