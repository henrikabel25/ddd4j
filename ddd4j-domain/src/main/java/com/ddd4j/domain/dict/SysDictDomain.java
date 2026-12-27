package com.ddd4j.domain.dict;

import com.ddd4j.domain.AbstractEventSourcingAggregateRoot;
import com.ddd4j.domain.dict.event.SysDictCreatedEvent;
import com.ddd4j.domain.dict.event.SysDictDeletedEvent;
import com.ddd4j.domain.dict.event.SysDictRestoredEvent;
import com.ddd4j.domain.dict.event.SysDictUpdatedEvent;
import com.ddd4j.domain.dict.event.SysDictWipedEvent;
import lombok.Data;
import lombok.EqualsAndHashCode;

@EqualsAndHashCode(callSuper = true)
@Data
public class SysDictDomain extends AbstractEventSourcingAggregateRoot {

    private DictId dictId;

    private DictBasicInfo dictBasicInfo;

    private DictExtendInfo dictExtendInfo;

    public void apply(SysDictCreatedEvent event) {
        this.dictId = new DictId(event.getEntityId());
        this.dictBasicInfo = new DictBasicInfo(event.getDictName(), event.getDictCode());
        this.dictExtendInfo = new DictExtendInfo(event.getSortOrder(), event.getDictStatus());
        super.setDeleteStatus(event.getDeleteStatus() != null ? event.getDeleteStatus() : false);
    }

    public void apply(SysDictUpdatedEvent event) {
        this.dictBasicInfo = new DictBasicInfo(event.getDictName(), event.getDictCode());
        this.dictExtendInfo = new DictExtendInfo(event.getSortOrder(), event.getDictStatus());
    }

    public void apply(SysDictDeletedEvent event) {
        super.setDeleteStatus(true);
    }

    public void apply(SysDictRestoredEvent event) {
        super.setDeleteStatus(false);
    }

    public void apply(SysDictWipedEvent event) {
        super.setDeleteStatus(true);
    }
}
