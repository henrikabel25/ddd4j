package com.ddd4j.application.service.role.dto;

import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import lombok.Data;

import java.io.Serializable;

@Data
public class SysRoleView implements Serializable {

    @JsonSerialize(using = ToStringSerializer.class)
    private Long id;

    private String roleName;

    private String roleCode;

    private String roleDesc;

    private Boolean roleStatus;

    private Boolean ownerStatus;

    @JsonSerialize(using = ToStringSerializer.class)
    private Long deptId;

    private Boolean deleteStatus;

    private Integer version;
}
