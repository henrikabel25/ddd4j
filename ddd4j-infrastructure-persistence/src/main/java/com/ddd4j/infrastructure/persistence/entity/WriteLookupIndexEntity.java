package com.ddd4j.infrastructure.persistence.entity;

import lombok.Data;
import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.Table;

import java.time.LocalDateTime;

@Data
@Table("write_lookup_index")
public class WriteLookupIndexEntity {

    @Id
    private Long id;

    private String entityType;

    private String lookupType;

    private String lookupKey;

    private Long entityId;

    private Long deptId;

    private String createBy;

    private LocalDateTime createTime;

    private String updateBy;

    private LocalDateTime updateTime;

    private Boolean deleteStatus;

    private Integer version;
}
