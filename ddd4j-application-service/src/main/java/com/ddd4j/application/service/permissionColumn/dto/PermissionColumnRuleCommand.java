package com.ddd4j.application.service.permissionColumn.dto;

import lombok.Data;

import java.io.Serializable;
import java.util.List;

@Data
public class PermissionColumnRuleCommand implements Serializable {

    private Long id;

    private String targetClass;

    private String action;

    private List<Long> roleIds;

    private List<Long> deptIds;

    private List<Long> deptTreeIds;

    private List<Long> postIds;

    private List<Long> userIds;

    private List<String> excludedFields;

    private Boolean deleteStatus;

}
