package com.ddd4j.domain.post;

import com.ddd4j.domain.AbstractEventSourcingAggregateRoot;
import com.ddd4j.domain.post.event.SysPostCreatedEvent;
import com.ddd4j.domain.post.event.SysPostDeletedEvent;
import com.ddd4j.domain.post.event.SysPostRestoredEvent;
import com.ddd4j.domain.post.event.SysPostUpdatedEvent;
import com.ddd4j.domain.post.event.SysPostWipedEvent;
import lombok.Data;
import lombok.EqualsAndHashCode;

@EqualsAndHashCode(callSuper = true)
@Data
public class SysPostDomain extends AbstractEventSourcingAggregateRoot {

    private PostId id;

    private PostBasicInfo postBasicInfo;

    private PostExtendInfo postExtendInfo;

    public void apply(SysPostCreatedEvent event) {
        this.id = new PostId(event.getEntityId());
        this.postBasicInfo = new PostBasicInfo(event.getPostCode(), event.getPostName());
        this.postExtendInfo = new PostExtendInfo(event.getParentId(), event.getSortOrder(), event.getPostStatus());
        super.setDeleteStatus(event.getDeleteStatus() != null ? event.getDeleteStatus() : false);
    }

    public void apply(SysPostUpdatedEvent event) {
        this.postBasicInfo = new PostBasicInfo(event.getPostCode(), event.getPostName());
        this.postExtendInfo = new PostExtendInfo(event.getParentId(), event.getSortOrder(), event.getPostStatus());
    }

    public void apply(SysPostDeletedEvent event) {
        super.setDeleteStatus(true);
    }

    public void apply(SysPostRestoredEvent event) {
        super.setDeleteStatus(false);
    }

    public void apply(SysPostWipedEvent event) {
        super.setDeleteStatus(true);
    }
}
