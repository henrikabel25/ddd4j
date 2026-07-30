package com.springddd.application.service.permissionRow.dto;

import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import lombok.Data;

import java.io.Serializable;

@Data
public class PermissionRowView implements Serializable {

    @JsonSerialize(using = ToStringSerializer.class)
    private Long menuId;

    @JsonSerialize(using = ToStringSerializer.class)
    private Long roleId;

    private String deptIds;

    private String postIds;

    private String deptTreeIds;

    @JsonSerialize(using = ToStringSerializer.class)
    private Long id;

    private String userIds;

}
