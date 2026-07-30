package com.springddd.application.service.permissionRow.dto;

import lombok.Data;

import java.io.Serializable;
import java.util.List;

/**
 * 单个授权行的四维度范围（控制台读模型）。
 */
@Data
public class PermissionRowScopeView implements Serializable {

    private List<Long> deptIds;

    private List<Long> deptTreeIds;

    private List<Long> postIds;

    private List<Long> userIds;
}
