package com.ddd4j.domain.role;

import com.ddd4j.domain.role.exception.RoleCodeNullException;
import com.ddd4j.domain.role.exception.RoleNameNullException;
import org.springframework.util.ObjectUtils;

public record RoleBasicInfo(String roleName, String roleCode, Boolean roleOwner) {

    public RoleBasicInfo {
        if (ObjectUtils.isEmpty(roleName)) {
            throw new RoleNameNullException();
        }
        if (ObjectUtils.isEmpty(roleCode)) {
            throw new RoleCodeNullException();
        }
    }
}
