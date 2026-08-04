package com.ddd4j.application.service.permissionColumn.dto;

import com.ddd4j.domain.permissionColumn.PermissionColumnRuleBasicInfo;
import lombok.Data;

import java.io.Serializable;
import java.util.List;

@Data
public class PermissionColumnRuleCommand implements Serializable {

    private Long id;

    private Long menuId;

    private List<Long> roleIds;

    private List<Long> deptIds;

    private List<Long> postIds;

    private List<Long> userIds;

    private List<PermissionColumnRuleBasicInfo.FieldRule> fieldRules;

    private Boolean deleteStatus;

}
