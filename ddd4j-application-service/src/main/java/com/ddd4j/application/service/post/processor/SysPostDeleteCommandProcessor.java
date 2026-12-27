package com.ddd4j.application.service.post.processor;

import com.ddd4j.domain.CommandProcessor;
import com.ddd4j.domain.CommandProcessorRegister;
import com.ddd4j.domain.DomainEvent;
import com.ddd4j.domain.post.SysPostDomain;
import com.ddd4j.domain.post.commands.SysPostDeleteCommand;
import com.ddd4j.domain.post.event.SysPostDeletedEvent;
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
public class SysPostDeleteCommandProcessor implements CommandProcessor<SysPostDomain, SysPostDeleteCommand>, ApplicationContextAware {

    @Override
    public List<DomainEvent> process(SysPostDomain domain, SysPostDeleteCommand command) {
        if (domain.getId() == null) {
            throw new PostNotFoundException(command.getEntityId());
        }
        SysPostDeletedEvent deleted = new SysPostDeletedEvent();
        deleted.setEventId(IdTemp.generateId());
        deleted.setEntityId(domain.getId().value());
        deleted.setEventTime(LocalDateTime.now());
        deleted.setEventType(deleted.getClass().getSimpleName());
        deleted.setSequenceNo(domain.nextSequenceNo());
        return List.of(deleted);
    }

    @Override
    public void setApplicationContext(@NonNull ApplicationContext applicationContext) throws BeansException {
        CommandProcessorRegister.registerCommandProcessor(SysPostDeleteCommand.class, this);
    }
}
