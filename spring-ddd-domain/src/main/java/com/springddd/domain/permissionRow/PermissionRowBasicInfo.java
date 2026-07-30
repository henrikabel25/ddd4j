package com.springddd.domain.permissionRow;

import com.springddd.domain.permissionRow.exception.PermissionRowMenuIdNullException;
import com.springddd.domain.permissionRow.exception.PermissionRowRoleIdNullException;
import com.springddd.domain.permissionRow.exception.PermissionRowScopeDuplicateException;

import java.util.List;

/**
 * 授权基本信息：角色 + 菜单/按钮 + 四个维度的行级数据范围目标集合。
 * 四个范围集合全空 = ALL（默认全部数据）；同维度内目标 ID 不允许重复。
 */
public record PermissionRowBasicInfo(Long roleId, Long menuId, List<Long> deptIds, List<Long> deptTreeIds,
                                     List<Long> postIds, List<Long> userIds) {

    public PermissionRowBasicInfo {
        if (roleId == null) {
            throw new PermissionRowRoleIdNullException();
        }
        if (menuId == null) {
            throw new PermissionRowMenuIdNullException();
        }
        deptIds = normalize(deptIds);
        deptTreeIds = normalize(deptTreeIds);
        postIds = normalize(postIds);
        userIds = normalize(userIds);
    }

    private static List<Long> normalize(List<Long> ids) {
        List<Long> normalized = ids == null ? List.of() : List.copyOf(ids);
        if (normalized.stream().distinct().count() != normalized.size()) {
            throw new PermissionRowScopeDuplicateException();
        }
        return normalized;
    }

    public boolean isScopeEmpty() {
        return deptIds.isEmpty() && deptTreeIds.isEmpty() && postIds.isEmpty() && userIds.isEmpty();
    }
}
