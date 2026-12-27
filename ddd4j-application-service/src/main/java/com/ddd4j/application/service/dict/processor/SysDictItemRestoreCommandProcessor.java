package com.ddd4j.application.service.dict.processor;

import com.ddd4j.domain.CommandProcessor;
import com.ddd4j.domain.CommandProcessorRegister;
import com.ddd4j.domain.DomainEvent;
import com.ddd4j.domain.dict.SysDictItemDomain;
import com.ddd4j.domain.dict.commands.SysDictItemRestoreCommand;
import com.ddd4j.domain.dict.event.SysDictItemRestoredEvent;
import com.ddd4j.domain.util.IdTemp;
import lombok.NonNull;
import org.springframework.beans.BeansException;
import org.springframework.context.ApplicationContext;
import org.springframework.context.ApplicationContextAware;
import org.springframework.stereotype.Component;
import java.time.LocalDateTime;
import java.util.List;

@Component
public class SysDictItemRestoreCommandProcessor implements CommandProcessor<SysDictItemDomain, SysDictItemRestoreCommand>, ApplicationContextAware {

    @Override
    public List<DomainEvent> process(SysDictItemDomain domain, SysDictItemRestoreCommand command) {
        SysDictItemRestoredEvent event = new SysDictItemRestoredEvent();
        event.setEventId(IdTemp.generateId());
        event.setEntityId(domain.getItemId().value());
        event.setEventTime(LocalDateTime.now());
        event.setEventType(event.getClass().getSimpleName());
        event.setSequenceNo(domain.nextSequenceNo());
        return List.of(event);
    }

    @Override
    public void setApplicationContext(@NonNull ApplicationContext applicationContext) throws BeansException {
        CommandProcessorRegister.registerCommandProcessor(SysDictItemRestoreCommand.class, this);
    }
}
