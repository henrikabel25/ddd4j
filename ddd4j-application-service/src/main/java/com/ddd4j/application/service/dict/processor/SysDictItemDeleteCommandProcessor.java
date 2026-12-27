package com.ddd4j.application.service.dict.processor;

import com.ddd4j.domain.CommandProcessor;
import com.ddd4j.domain.CommandProcessorRegister;
import com.ddd4j.domain.DomainEvent;
import com.ddd4j.domain.dict.SysDictItemDomain;
import com.ddd4j.domain.dict.commands.SysDictItemDeleteCommand;
import com.ddd4j.domain.dict.event.SysDictItemDeletedEvent;
import com.ddd4j.domain.util.IdTemp;
import lombok.NonNull;
import org.springframework.beans.BeansException;
import org.springframework.context.ApplicationContext;
import org.springframework.context.ApplicationContextAware;
import org.springframework.stereotype.Component;
import java.time.LocalDateTime;
import java.util.List;

@Component
public class SysDictItemDeleteCommandProcessor implements CommandProcessor<SysDictItemDomain, SysDictItemDeleteCommand>, ApplicationContextAware {

    @Override
    public List<DomainEvent> process(SysDictItemDomain domain, SysDictItemDeleteCommand command) {
        SysDictItemDeletedEvent event = new SysDictItemDeletedEvent();
        event.setEventId(IdTemp.generateId());
        event.setEntityId(domain.getItemId().value());
        event.setEventTime(LocalDateTime.now());
        event.setEventType(event.getClass().getSimpleName());
        event.setSequenceNo(domain.nextSequenceNo());
        return List.of(event);
    }

    @Override
    public void setApplicationContext(@NonNull ApplicationContext applicationContext) throws BeansException {
        CommandProcessorRegister.registerCommandProcessor(SysDictItemDeleteCommand.class, this);
    }
}
