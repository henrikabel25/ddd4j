package com.ddd4j.application.service.permissionColumn.dto;

import com.ddd4j.domain.permissionColumn.PermissionColumnRuleBasicInfo;
import lombok.Data;

import java.io.Serializable;
import java.util.List;

@Data
public class PermissionColumnRuleCommand implements Serializable {

    private Long id;

    /**
     * 页面菜单 id（menu_type=2，D1 坐标收敛后不再填按钮 id）。
     */
    private Long menuId;

    /**
     * 实体组：权限码前两段（如 {@code sys:user}、{@code gen:table}），规则的实际挂载粒度（D18）。
     */
    private String entityGroup;

    private List<Long> roleIds;

    private List<Long> deptIds;

    private List<Long> postIds;

    private List<Long> userIds;

    private List<PermissionColumnRuleBasicInfo.FieldRule> fieldRules;

    private Boolean deleteStatus;

}
