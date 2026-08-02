package com.ddd4j.domain;


import lombok.Data;

import java.time.LocalDateTime;

@Data
public abstract class AbstractDomainMask {

    private Long deptId;

    private String createBy;

    private LocalDateTime createTime;

    private String updateBy;

    private LocalDateTime updateTime;

    private Boolean deleteStatus;

    private Integer version;
}
