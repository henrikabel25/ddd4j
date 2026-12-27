package com.ddd4j.infrastructure.persistence.entity.event;

import com.ddd4j.infrastructure.persistence.utils.EventEntity;
import lombok.Data;

import java.time.LocalDateTime;

@Data
public class StoredEventEntity implements EventEntity {

    private Long eventId;

    private Long entityId;

    private String eventData;

    private LocalDateTime eventTime;

    private String eventType;

    private Long sequenceNo;

    private Boolean deleteStatus;

    private String createBy;

    private LocalDateTime createTime;

    private String updateBy;

    private LocalDateTime updateTime;

    private Integer version;
}
