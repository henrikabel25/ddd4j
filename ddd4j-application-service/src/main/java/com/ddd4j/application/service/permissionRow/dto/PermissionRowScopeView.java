package com.ddd4j.application.service.permissionRow.dto;

import lombok.Data;

import java.io.Serializable;
import java.util.List;

/**
 * Scope dimensions of one grant, read model for the console.
 */
@Data
public class PermissionRowScopeView implements Serializable {

    private List<Long> deptIds;

    private List<Long> deptTreeIds;

    private List<Long> postIds;

    private List<Long> userIds;

    private List<Long> roleIds;
}
