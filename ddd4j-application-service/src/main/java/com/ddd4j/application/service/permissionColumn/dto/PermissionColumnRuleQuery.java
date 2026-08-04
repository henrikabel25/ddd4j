package com.ddd4j.application.service.permissionColumn.dto;

import lombok.Data;
import lombok.experimental.FieldNameConstants;
import java.io.Serializable;

@Data
@FieldNameConstants
public class PermissionColumnRuleQuery implements Serializable {

    private String roleIds;

    private Long menuId;

    private Long id;

    private String deptIds;

    private String postIds;

    private String userIds;

    private String fieldRules;

    private Boolean deleteStatus;

}
