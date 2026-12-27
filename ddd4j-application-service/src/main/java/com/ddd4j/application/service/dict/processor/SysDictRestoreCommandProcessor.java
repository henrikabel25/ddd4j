package com.ddd4j.application.service.dict.processor;

import com.ddd4j.domain.CommandProcessor;
import com.ddd4j.domain.CommandProcessorRegister;
import com.ddd4j.domain.DomainEvent;
import com.ddd4j.domain.dict.SysDictDomain;
import com.ddd4j.domain.dict.commands.SysDictRestoreCommand;
import com.ddd4j.domain.dict.event.SysDictRestoredEvent;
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
public class SysDictRestoreCommandProcessor implements CommandProcessor<SysDictDomain, SysDictRestoreCommand>, ApplicationContextAware {

    @Override
    public List<DomainEvent> process(SysDictDomain domain, SysDictRestoreCommand command) {
        if (domain.getDictId() == null) {
            throw new DictIdNullException();
        }
        SysDictRestoredEvent event = new SysDictRestoredEvent();
        event.setEventId(IdTemp.generateId());
        event.setEntityId(domain.getDictId().value());
        event.setEventTime(LocalDateTime.now());
        event.setEventType(event.getClass().getSimpleName());
        event.setSequenceNo(domain.nextSequenceNo());
        return List.of(event);
    }

    @Override
    public void setApplicationContext(@NonNull ApplicationContext applicationContext) throws BeansException {
        CommandProcessorRegister.registerCommandProcessor(SysDictRestoreCommand.class, this);
    }
}
