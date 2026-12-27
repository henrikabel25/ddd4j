package com.ddd4j.domain.user;

import com.ddd4j.domain.AbstractEventSourcingAggregateRoot;
import com.ddd4j.domain.dept.exception.DeptIdNullException;
import com.ddd4j.domain.user.event.SysUserEvent;
import lombok.Data;
import lombok.EqualsAndHashCode;
import org.springframework.util.ObjectUtils;

@EqualsAndHashCode(callSuper = true)
@Data
public class SysUserDomain extends AbstractEventSourcingAggregateRoot {

    private UserId userId;

    private Account account;

    private ExtendInfo extendInfo;

    public void create() {}

    public void updateUser(Account newAccount, ExtendInfo newExtendInfo, Long deptId) {
        this.account = newAccount;
        this.extendInfo = newExtendInfo;
        if (ObjectUtils.isEmpty(deptId)) {
            throw new DeptIdNullException();
        }
        super.setDeptId(deptId);
    }

    public void delete() {
        super.setDeleteStatus(true);
    }

    public void restore() {
        super.setDeleteStatus(false);
    }

    public void updateUserStatus(Boolean status) {
        this.account.setLockStatus(status);
    }

    public void apply(SysUserEvent event) {
        this.userId = new UserId(event.getEntityId());
        Account newAccount = new Account();
        newAccount.setUsername(new Username(event.getUsername()));
        newAccount.setPassword(new Password(event.getPassword()));
        newAccount.setPhone(event.getPhone());
        newAccount.setEmail(event.getEmail());
        newAccount.setLockStatus(event.getLockStatus());
        this.account = newAccount;

        ExtendInfo newExtendInfo = new ExtendInfo();
        newExtendInfo.setAvatar(event.getAvatar());
        newExtendInfo.setSex(event.getSex());
        this.extendInfo = newExtendInfo;

        super.setDeptId(event.getDeptId());
        super.setDeleteStatus(event.getDeleteStatus() != null ? event.getDeleteStatus() : false);
    }
}
