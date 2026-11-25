package com.ddd4j.application.service.testUser;

import com.ddd4j.domain.testUser.*;
import org.springframework.stereotype.Component;

@Component
public class TestUserDomainFactoryImpl implements TestUserDomainFactory {

    @Override
    public TestUserDomain newInstance(TestUserInfo testUserInfo, TestUserColumn testUserColumn, TestUserExtendInfo testUserExtendInfo) {
        TestUserDomain domain = new TestUserDomain();
        domain.setTestUserInfo(testUserInfo);
        domain.setTestUserColumn(testUserColumn);
        domain.setTestUserExtendInfo(testUserExtendInfo);
        return domain;
    }
}
