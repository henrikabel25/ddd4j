package com.ddd4j.application.service.dict.processor;

import com.ddd4j.domain.CommandProcessor;
import com.ddd4j.domain.CommandProcessorRegister;
import com.ddd4j.domain.DomainEvent;
import com.ddd4j.domain.dict.DictItemBasicInfo;
import com.ddd4j.domain.dict.DictItemExtendInfo;
import com.ddd4j.domain.dict.SysDictItemDomain;
import com.ddd4j.domain.dict.commands.SysDictItemUpdateCommand;
import com.ddd4j.domain.dict.event.SysDictItemUpdatedEvent;
import com.ddd4j.domain.util.IdTemp;
import lombok.NonNull;
import org.springframework.beans.BeansException;
import org.springframework.context.ApplicationContext;
import org.springframework.context.ApplicationContextAware;
import org.springframework.stereotype.Component;
import java.time.LocalDateTime;
import java.util.List;

@Component
public class SysDictItemUpdateCommandProcessor implements CommandProcessor<SysDictItemDomain, SysDictItemUpdateCommand>, ApplicationContextAware {

    @Override
    public List<DomainEvent> process(SysDictItemDomain domain, SysDictItemUpdateCommand command) {
        DictItemBasicInfo basicInfo = new DictItemBasicInfo(command.getItemLabel(), command.getItemValue());
        DictItemExtendInfo extendInfo = new DictItemExtendInfo(command.getSortOrder(), command.getItemStatus());

        SysDictItemUpdatedEvent updated = new SysDictItemUpdatedEvent();
        updated.setEventId(IdTemp.generateId());
        updated.setEntityId(domain.getItemId().value());
        updated.setEventTime(LocalDateTime.now());
        updated.setEventType(updated.getClass().getSimpleName());
        updated.setSequenceNo(domain.nextSequenceNo());
        updated.setItemLabel(basicInfo.itemLabel());
        updated.setItemValue(basicInfo.itemValue());
        updated.setSortOrder(extendInfo.sortOrder());
        updated.setItemStatus(extendInfo.itemStatus());
        return List.of(updated);
    }

    @Override
    public void setApplicationContext(@NonNull ApplicationContext applicationContext) throws BeansException {
        CommandProcessorRegister.registerCommandProcessor(SysDictItemUpdateCommand.class, this);
    }
}
