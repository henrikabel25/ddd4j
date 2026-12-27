package com.ddd4j.application.service.dict;

import com.ddd4j.domain.dict.SysDictDomain;
import com.ddd4j.domain.dict.SysDictDomainFactory;
import org.springframework.stereotype.Component;

@Component
public class SysDictDomainFactoryImpl implements SysDictDomainFactory {

    @Override
    public SysDictDomain newInstance() {
        return new SysDictDomain();
    }
}
