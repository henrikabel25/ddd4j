package com.ddd4j.domain.dict;

public interface SysDictItemDomainFactory {

    SysDictItemDomain newInstance(DictId dictId, DictItemBasicInfo basicInfo, DictItemExtendInfo extendInfo);
}
