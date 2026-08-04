package com.ddd4j.domain.dict;

public interface SysDictDomainFactory {

    SysDictDomain newInstance(DictBasicInfo dictBasicInfo, DictExtendInfo dictExtendInfo);
}
