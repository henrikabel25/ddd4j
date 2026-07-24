package com.springddd.application.service.permissionRow.dto;

import lombok.Data;
import lombok.experimental.FieldNameConstants;
import java.io.Serializable;

@Data
@FieldNameConstants
public class PermissionRowQuery implements Serializable {

    private Long menuId;

    private Long roleId;

    private String deptIds;

    private String postIds;

    private String deptTreeIds;

    private Long id;

    private String userIds;

    private Boolean deleteStatus;

}
