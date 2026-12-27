package com.ddd4j.domain.dict;

import com.ddd4j.domain.AbstractEventSourcingAggregateRoot;
import com.ddd4j.domain.dict.event.SysDictItemCreatedEvent;
import com.ddd4j.domain.dict.event.SysDictItemDeletedEvent;
import com.ddd4j.domain.dict.event.SysDictItemRestoredEvent;
import com.ddd4j.domain.dict.event.SysDictItemUpdatedEvent;
import com.ddd4j.domain.dict.event.SysDictItemWipedEvent;
import lombok.Data;
import lombok.EqualsAndHashCode;

@EqualsAndHashCode(callSuper = true)
@Data
public class SysDictItemDomain extends AbstractEventSourcingAggregateRoot {

    private DictItemId itemId;

    private DictId dictId;

    private DictItemBasicInfo itemBasicInfo;

    private DictItemExtendInfo itemExtendInfo;

    public void apply(SysDictItemCreatedEvent event) {
        this.itemId = new DictItemId(event.getEntityId());
        this.dictId = new DictId(event.getDictId());
        this.itemBasicInfo = new DictItemBasicInfo(event.getItemLabel(), event.getItemValue());
        this.itemExtendInfo = new DictItemExtendInfo(event.getSortOrder(), event.getItemStatus());
        super.setDeleteStatus(event.getDeleteStatus() != null ? event.getDeleteStatus() : false);
    }

    public void apply(SysDictItemUpdatedEvent event) {
        this.itemBasicInfo = new DictItemBasicInfo(event.getItemLabel(), event.getItemValue());
        this.itemExtendInfo = new DictItemExtendInfo(event.getSortOrder(), event.getItemStatus());
    }

    public void apply(SysDictItemDeletedEvent event) {
        super.setDeleteStatus(true);
    }

    public void apply(SysDictItemRestoredEvent event) {
        super.setDeleteStatus(false);
    }

    public void apply(SysDictItemWipedEvent event) {
        super.setDeleteStatus(true);
    }
}
