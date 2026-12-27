package com.ddd4j.infrastructure.persistence.utils;

import java.time.LocalDateTime;

public interface EventEntity {

    Long getEventId();

    void setEventId(Long eventId);

    Long getEntityId();

    void setEntityId(Long entityId);

    String getEventData();

    void setEventData(String eventData);

    LocalDateTime getEventTime();

    void setEventTime(LocalDateTime eventTime);

    String getEventType();

    void setEventType(String eventType);

    Long getSequenceNo();

    void setSequenceNo(Long sequenceNo);

    Boolean getDeleteStatus();

    void setDeleteStatus(Boolean deleteStatus);

    String getCreateBy();

    void setCreateBy(String createBy);

    LocalDateTime getCreateTime();

    void setCreateTime(LocalDateTime createTime);

    String getUpdateBy();

    void setUpdateBy(String updateBy);

    LocalDateTime getUpdateTime();

    void setUpdateTime(LocalDateTime updateTime);

    Integer getVersion();

    void setVersion(Integer version);
}
