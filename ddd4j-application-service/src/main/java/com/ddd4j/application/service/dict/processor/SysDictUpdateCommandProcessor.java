package com.ddd4j.application.service.dict.processor;

import com.ddd4j.domain.CommandProcessor;
import com.ddd4j.domain.CommandProcessorRegister;
import com.ddd4j.domain.DomainEvent;
import com.ddd4j.domain.dict.DictBasicInfo;
import com.ddd4j.domain.dict.DictExtendInfo;
import com.ddd4j.domain.dict.SysDictDomain;
import com.ddd4j.domain.dict.commands.SysDictUpdateCommand;
import com.ddd4j.domain.dict.event.SysDictUpdatedEvent;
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
public class SysDictUpdateCommandProcessor implements CommandProcessor<SysDictDomain, SysDictUpdateCommand>, ApplicationContextAware {

    @Override
    public List<DomainEvent> process(SysDictDomain domain, SysDictUpdateCommand command) {
        if (domain.getDictId() == null) {
            throw new DictIdNullException();
        }
        DictBasicInfo basicInfo = new DictBasicInfo(command.getDictName(), command.getDictCode());
        DictExtendInfo extendInfo = new DictExtendInfo(command.getSortOrder(), command.getDictStatus());

        SysDictUpdatedEvent updated = new SysDictUpdatedEvent();
        updated.setEventId(IdTemp.generateId());
        updated.setEntityId(domain.getDictId().value());
        updated.setEventTime(LocalDateTime.now());
        updated.setEventType(updated.getClass().getSimpleName());
        updated.setSequenceNo(domain.nextSequenceNo());
        updated.setDictName(basicInfo.dictName());
        updated.setDictCode(basicInfo.dictCode());
        updated.setSortOrder(extendInfo.sortOrder());
        updated.setDictStatus(extendInfo.dictStatus());
        return List.of(updated);
    }

    @Override
    public void setApplicationContext(@NonNull ApplicationContext applicationContext) throws BeansException {
        CommandProcessorRegister.registerCommandProcessor(SysDictUpdateCommand.class, this);
    }
}
