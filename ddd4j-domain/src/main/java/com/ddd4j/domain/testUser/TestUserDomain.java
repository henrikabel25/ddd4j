package com.ddd4j.domain.testUser;

import com.ddd4j.domain.AbstractDomainMask;
import lombok.Data;
import lombok.EqualsAndHashCode;

@EqualsAndHashCode(callSuper = true)
@Data
public class TestUserDomain extends AbstractDomainMask {

    private TestUserId testUserId;

    private TestUserInfo testUserInfo;

    private TestUserColumn testUserColumn;

    private TestUserExtendInfo testUserExtendInfo;

    public void create() {}

    public void update(TestUserInfo testUserInfo, TestUserColumn testUserColumn, TestUserExtendInfo testUserExtendInfo) {
        this.testUserInfo = testUserInfo;
        this.testUserColumn = testUserColumn;
        this.testUserExtendInfo = testUserExtendInfo;
    }

    public void delete() {
        super.setDeleteStatus(true);
    }

    public void restore() {
        super.setDeleteStatus(false);
    }
}
