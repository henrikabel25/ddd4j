package com.ddd4j.infrastructure.persistence.entity.event;

import com.ddd4j.domain.util.IdGenerate;
import com.ddd4j.infrastructure.persistence.utils.EventEntity;
import lombok.Data;
import org.springframework.data.annotation.CreatedBy;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.LastModifiedBy;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.annotation.Version;
import org.springframework.data.relational.core.mapping.Table;

import java.time.LocalDateTime;

@Data
@Table("event_sys_dict_item")
public class EventSysDictItemEntity implements EventEntity {

    @Id
    @IdGenerate
    private Long eventId;

    private Long entityId;

    private String eventData;

    private LocalDateTime eventTime;

    private String eventType;

    private Long sequenceNo;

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
