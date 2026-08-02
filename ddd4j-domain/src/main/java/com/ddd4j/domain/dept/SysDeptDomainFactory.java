package com.ddd4j.domain.dept;

public interface SysDeptDomainFactory {

    SysDeptDomain newInstance(DeptId parentId, DeptBasicInfo basicInfo, DeptExtendInfo extendInfo);
}
