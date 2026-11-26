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

    private String targetClass;

    private String action;

    private String roleIds;

    private String deptIds;

    private String deptTreeIds;

    private String postIds;

    private String userIds;

    private String excludedFields;

}
