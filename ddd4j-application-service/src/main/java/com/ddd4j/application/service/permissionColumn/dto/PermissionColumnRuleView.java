package com.ddd4j.application.service.permissionColumn.dto;

import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import lombok.Data;

import java.io.Serializable;

@Data
public class PermissionColumnRuleView implements Serializable {

    @JsonSerialize(using = ToStringSerializer.class)
    private Long id;

    @JsonSerialize(using = ToStringSerializer.class)
    private Long menuId;

    /**
     * 实体组（权限码前两段，D18）：与 menuId 共同构成规则的挂载坐标 (页面, 组)。
     */
    private String entityGroup;

    private String roleIds;

    private String deptIds;

    private String postIds;

    private String userIds;

    private String fieldRules;

}
