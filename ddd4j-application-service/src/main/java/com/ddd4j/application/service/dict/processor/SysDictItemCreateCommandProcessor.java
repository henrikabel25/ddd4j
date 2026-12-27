package com.ddd4j.application.service.dict.processor;

import com.ddd4j.domain.CommandProcessor;
import com.ddd4j.domain.CommandProcessorRegister;
import com.ddd4j.domain.DomainEvent;
import com.ddd4j.domain.dict.DictItemBasicInfo;
import com.ddd4j.domain.dict.DictItemExtendInfo;
import com.ddd4j.domain.dict.SysDictItemDomain;
import com.ddd4j.domain.dict.commands.SysDictItemCreateCommand;
import com.ddd4j.domain.dict.event.SysDictItemCreatedEvent;
import com.ddd4j.domain.dict.exception.DictIdNullException;
import com.ddd4j.domain.util.IdTemp;
import lombok.NonNull;
import org.springframework.beans.BeansException;
import org.springframework.context.ApplicationContext;
import org.springframework.context.ApplicationContextAware;
import org.springframework.stereotype.Component;
import java.time.LocalDateTime;
import java.util.List;

@Component
public class SysDictItemCreateCommandProcessor implements CommandProcessor<SysDictItemDomain, SysDictItemCreateCommand>, ApplicationContextAware {

    @Override
    public List<DomainEvent> process(SysDictItemDomain domain, SysDictItemCreateCommand command) {
        if (command.getDictId() == null) {
            throw new DictIdNullException();
        }
        DictItemBasicInfo basicInfo = new DictItemBasicInfo(command.getItemLabel(), command.getItemValue());
        DictItemExtendInfo extendInfo = new DictItemExtendInfo(command.getSortOrder(), command.getItemStatus());

        long entityId = IdTemp.generateId();
        SysDictItemCreatedEvent created = new SysDictItemCreatedEvent();
        created.setEventId(IdTemp.generateId());
        created.setEntityId(entityId);
        created.setEventTime(LocalDateTime.now());
        created.setEventType(created.getClass().getSimpleName());
        created.setSequenceNo(domain.nextSequenceNo());
        created.setRequestId(command.getRequestId());
        created.setDictId(command.getDictId());
        created.setItemLabel(basicInfo.itemLabel());
        created.setItemValue(basicInfo.itemValue());
        created.setSortOrder(extendInfo.sortOrder());
        created.setItemStatus(extendInfo.itemStatus());
        created.setDeleteStatus(false);
        command.setEntityId(entityId);
        return List.of(created);
    }

    @Override
    public void setApplicationContext(@NonNull ApplicationContext applicationContext) throws BeansException {
        CommandProcessorRegister.registerCommandProcessor(SysDictItemCreateCommand.class, this);
    }
}
