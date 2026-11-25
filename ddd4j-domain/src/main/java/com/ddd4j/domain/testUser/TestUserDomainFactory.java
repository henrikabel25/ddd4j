package com.ddd4j.domain.testUser;

public interface TestUserDomainFactory {

    TestUserDomain newInstance(TestUserInfo testUserInfo, TestUserColumn testUserColumn, TestUserExtendInfo testUserExtendInfo);
}