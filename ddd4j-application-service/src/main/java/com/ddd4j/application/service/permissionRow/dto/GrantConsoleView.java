package com.ddd4j.application.service.permissionRow.dto;

import com.ddd4j.application.service.menu.dto.SysMenuView;
import com.ddd4j.application.service.permissionColumn.dto.DataClassSummaryView;
import lombok.Data;

import java.io.Serializable;
import java.util.List;
import java.util.Map;

/**
 * Grant console payload: menu tree, granted ids, row scopes, grant-set stamp.
 */
@Data
public class GrantConsoleView implements Serializable {

    private List<SysMenuView> menuTree;

    private List<Long> checkedMenuIds;

    private Map<Long, PermissionRowScopeView> scopes;

    private List<DataClassSummaryView> scopeClasses;

    private Map<String, PermissionRowScopeView> classScopes;

    private String version;
}
