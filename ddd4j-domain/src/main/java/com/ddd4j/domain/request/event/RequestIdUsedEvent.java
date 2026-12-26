package com.ddd4j.domain.request.event;

import com.ddd4j.domain.DomainEvent;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDateTime;

@EqualsAndHashCode(callSuper = true)
@Data
public class RequestIdUsedEvent extends DomainEvent {

    private String usedApi;

    private Long repeatCount;

    private String createBy;

    private LocalDateTime createTime;
}
