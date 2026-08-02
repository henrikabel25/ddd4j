package com.ddd4j.domain.role;

import com.ddd4j.domain.role.exception.RoleStatusNullException;
import org.springframework.util.ObjectUtils;

public record RoleExtendInfo(String roleDesc, Boolean roleStatus) {

    public RoleExtendInfo {
        if (ObjectUtils.isEmpty(roleStatus)) {
            throw new RoleStatusNullException();
        }
    }
}
