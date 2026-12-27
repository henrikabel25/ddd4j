package com.ddd4j.application.service.post.processor;

import com.ddd4j.domain.CommandProcessor;
import com.ddd4j.domain.CommandProcessorRegister;
import com.ddd4j.domain.DomainEvent;
import com.ddd4j.domain.post.SysPostDomain;
import com.ddd4j.domain.post.commands.SysPostWipeCommand;
import com.ddd4j.domain.post.event.SysPostWipedEvent;
import com.ddd4j.domain.post.exception.PostNotFoundException;
import com.ddd4j.domain.util.IdTemp;
import lombok.NonNull;
import org.springframework.beans.BeansException;
import org.springframework.context.ApplicationContext;
import org.springframework.context.ApplicationContextAware;
import org.springframework.stereotype.Component;
import java.time.LocalDateTime;
import java.util.List;

@Component
public class SysPostWipeCommandProcessor implements CommandProcessor<SysPostDomain, SysPostWipeCommand>, ApplicationContextAware {

    @Override
    public List<DomainEvent> process(SysPostDomain domain, SysPostWipeCommand command) {
        if (domain.getId() == null) {
            throw new PostNotFoundException(command.getEntityId());
        }
        SysPostWipedEvent wiped = new SysPostWipedEvent();
        wiped.setEventId(IdTemp.generateId());
        wiped.setEntityId(domain.getId().value());
        wiped.setEventTime(LocalDateTime.now());
        wiped.setEventType(wiped.getClass().getSimpleName());
        wiped.setSequenceNo(domain.nextSequenceNo());
        return List.of(wiped);
    }

    @Override
    public void setApplicationContext(@NonNull ApplicationContext applicationContext) throws BeansException {
        CommandProcessorRegister.registerCommandProcessor(SysPostWipeCommand.class, this);
    }
}
