package com.ddd4j.application.service.dict.processor;

import com.ddd4j.domain.CommandProcessor;
import com.ddd4j.domain.CommandProcessorRegister;
import com.ddd4j.domain.DomainEvent;
import com.ddd4j.domain.dict.DictBasicInfo;
import com.ddd4j.domain.dict.DictExtendInfo;
import com.ddd4j.domain.dict.SysDictDomain;
import com.ddd4j.domain.dict.commands.SysDictCreateCommand;
import com.ddd4j.domain.dict.event.SysDictCreatedEvent;
import com.ddd4j.domain.util.IdTemp;
import lombok.NonNull;
import org.springframework.beans.BeansException;
import org.springframework.context.ApplicationContext;
import org.springframework.context.ApplicationContextAware;
import org.springframework.stereotype.Component;
import java.time.LocalDateTime;
import java.util.List;

@Component
public class SysDictCreateCommandProcessor implements CommandProcessor<SysDictDomain, SysDictCreateCommand>, ApplicationContextAware {

    @Override
    public List<DomainEvent> process(SysDictDomain domain, SysDictCreateCommand command) {
        DictBasicInfo basicInfo = new DictBasicInfo(command.getDictName(), command.getDictCode());
        DictExtendInfo extendInfo = new DictExtendInfo(command.getSortOrder(), command.getDictStatus());

        long entityId = IdTemp.generateId();
        SysDictCreatedEvent created = new SysDictCreatedEvent();
        created.setEventId(IdTemp.generateId());
        created.setEntityId(entityId);
        created.setEventTime(LocalDateTime.now());
        created.setEventType(created.getClass().getSimpleName());
        created.setSequenceNo(domain.nextSequenceNo());
        created.setRequestId(command.getRequestId());
        created.setDictName(basicInfo.dictName());
        created.setDictCode(basicInfo.dictCode());
        created.setSortOrder(extendInfo.sortOrder());
        created.setDictStatus(extendInfo.dictStatus());
        created.setDeleteStatus(false);
        command.setEntityId(entityId);
        return List.of(created);
    }

    @Override
    public void setApplicationContext(@NonNull ApplicationContext applicationContext) throws BeansException {
        CommandProcessorRegister.registerCommandProcessor(SysDictCreateCommand.class, this);
    }
}
