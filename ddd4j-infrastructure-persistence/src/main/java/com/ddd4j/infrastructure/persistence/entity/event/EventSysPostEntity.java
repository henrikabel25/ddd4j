package com.ddd4j.infrastructure.persistence.entity.event;

import lombok.Data;
import org.springframework.data.annotation.*;
import org.springframework.data.relational.core.mapping.Table;

import java.time.LocalDateTime;

@Data
@Table("event_sys_post")
public class EventSysPost {

    private Long eventId;

    private Long entityId;

    private String eventData;

    private LocalDateTime eventTime;

    private String eventType;

    private Boolean deleteStatus;

    @CreatedBy
    private String createBy;

    @CreatedDate
    private LocalDateTime createTime;

    @LastModifiedBy
    private String updateBy;

    @LastModifiedDate
    private LocalDateTime updateTime;

    @Version
    private Integer version;
}
