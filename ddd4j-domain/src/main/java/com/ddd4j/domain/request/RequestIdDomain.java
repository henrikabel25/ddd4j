package com.ddd4j.domain.request;

import com.ddd4j.domain.AbstractEventSourcingAggregateRoot;
import com.ddd4j.domain.request.event.RequestIdRepeatedEvent;
import com.ddd4j.domain.request.event.RequestIdUsedEvent;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDateTime;

@EqualsAndHashCode(callSuper = true)
@Data
public class RequestIdDomain extends AbstractEventSourcingAggregateRoot {

    private RequestId id;

    private String usedApi;

    private Long repeatCount;

    private String createBy;

    private LocalDateTime createTime;

    public void apply(RequestIdUsedEvent event) {
        this.id = new RequestId(event.getEntityId());
        this.usedApi = event.getUsedApi();
        this.repeatCount = event.getRepeatCount() == null ? 0L : event.getRepeatCount();
        this.createBy = event.getCreateBy();
        this.createTime = event.getCreateTime();
    }

    public void apply(RequestIdRepeatedEvent event) {
        if (this.id == null) {
            this.id = new RequestId(event.getEntityId());
        }
        if (event.getRepeatCount() != null) {
            this.repeatCount = event.getRepeatCount();
        } else {
            this.repeatCount = (this.repeatCount == null ? 0L : this.repeatCount) + 1;
        }
    }
}
