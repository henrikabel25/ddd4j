package com.ddd4j.application.service.dept.dto;

import lombok.Data;

import java.io.Serializable;

@Data
public class SysDeptCommand implements Serializable {

    private Long id;

    private Long parentId;

    private String deptName;

    private Integer sortOrder;

    private Boolean deptStatus;

    private Boolean deleteStatus;
}
