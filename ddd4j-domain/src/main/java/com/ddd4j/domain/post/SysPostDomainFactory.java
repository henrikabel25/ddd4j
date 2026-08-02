package com.ddd4j.domain.post;

public interface SysPostDomainFactory {

    SysPostDomain newInstance(PostBasicInfo basicInfo, PostExtendInfo extendInfo);
}
