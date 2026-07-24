package com.springddd.application.service.permissionRow.dto;

import lombok.Data;

import java.io.Serializable;
import java.util.List;

@Data
public class PermissionRowCommand implements Serializable {

    private Long menuId;

    private Long roleId;

    private List<Long> deptIds;

    private List<Long> postIds;

    private List<Long> deptTreeIds;

    private Long id;

    private List<Long> userIds;

    private Boolean deleteStatus;

}
