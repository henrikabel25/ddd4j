package com.ddd4j.application.service.permissionRow.dto;

import com.ddd4j.application.service.menu.dto.SysMenuView;
import com.ddd4j.application.service.permissionColumn.dto.DataClassSummaryView;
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

    /**
     * 老口径：{@code permission_row} 上四个范围列的现值，key = menuId。
     * 本期起只停写不删列，界面不再据此编辑，留着只为迁移脚本与"迁前配了不生效"的对照可查。
     */
    private Map<Long, PermissionRowScopeView> scopes;

    /**
     * 行范围可选的数据类清单（只含读侧 View 类；库里已存但清单里没有的类带 known=false 摆在末尾）。
     */
    private List<DataClassSummaryView> scopeClasses;

    /**
     * 行范围：{@code permission_scope} 的现值，key = 数据类全限定名。界面"数据范围"区据此回显。
     */
    private Map<String, PermissionRowScopeView> classScopes;

    /**
     * 授权集合版本戳（count:sum(version):max(update_time)，跨 permission_row 与 permission_scope）：
     * 该角色授权行或范围行任何增删改都会改变，保存时须原样回传 saveByRole 做乐观锁比对。
     */
    private String version;
}
