package com.springddd.application.service.permissionRow.dto;

import com.springddd.application.service.menu.dto.SysMenuView;
import lombok.Data;

import java.io.Serializable;
import java.util.List;
import java.util.Map;

/**
 * 授权控制台组合查询结果：菜单树（含按钮）+ 已勾选菜单 + 各行范围 + 授权集合版本戳。
 */
@Data
public class GrantConsoleView implements Serializable {

    private List<SysMenuView> menuTree;

    private List<Long> checkedMenuIds;

    private Map<Long, PermissionRowScopeView> scopes;

    /**
     * 授权集合版本戳（count:sum(version):max(update_time)）：该角色授权行任何增删改都会改变，
     * 保存时须原样回传 saveByRole 做乐观锁比对。
     */
    private String version;
}
