package com.ddd4j.application.service.permissionColumn.dto;

import lombok.Data;
import lombok.experimental.FieldNameConstants;
import java.io.Serializable;

@Data
@FieldNameConstants
public class PermissionColumnRuleQuery implements Serializable {

    private String roleIds;

    private Long menuId;

    /**
     * 实体组（权限码前两段，D18）：列表/回收站按 (页面, 组) 坐标过滤，空白 = 不过滤。
     * 组名精确相等比较（{@code gen:column} 与 {@code gen:columns} 两组互不牵连，禁止 contains/前缀）。
     */
    private String entityGroup;

    private Long id;

    private String deptIds;

    private String postIds;

    private String userIds;

    private String fieldRules;

    private Boolean deleteStatus;

}
