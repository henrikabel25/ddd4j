package com.ddd4j.domain.user;

import com.ddd4j.domain.AbstractEventSourcingAggregateRoot;
import com.ddd4j.domain.user.event.SysUserPostEvent;
import lombok.Data;
import lombok.EqualsAndHashCode;

@EqualsAndHashCode(callSuper = true)
@Data
public class SysUserPostDomain extends AbstractEventSourcingAggregateRoot {

    private UserPostId id;

    private UserPostInfo userPostInfo;

    public void create() {}

    public void update(UserPostInfo info) {
        this.userPostInfo = info;
    }

    public void delete() {
        super.setDeleteStatus(true);
    }

    public void restore() {
        super.setDeleteStatus(false);
    }

    public void apply(SysUserPostEvent event) {
        this.id = new UserPostId(event.getEntityId());
        this.userPostInfo = new UserPostInfo(event.getUserId(), event.getPostId());
        super.setDeleteStatus(event.getDeleteStatus() != null ? event.getDeleteStatus() : false);
    }
}
