package com.ddd4j.application.service.post.processor;

import com.ddd4j.domain.CommandProcessor;
import com.ddd4j.domain.CommandProcessorRegister;
import com.ddd4j.domain.DomainEvent;
import com.ddd4j.domain.post.SysPostDomain;
import com.ddd4j.domain.post.commands.SysPostRestoreCommand;
import com.ddd4j.domain.post.event.SysPostRestoredEvent;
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
public class SysPostRestoreCommandProcessor implements CommandProcessor<SysPostDomain, SysPostRestoreCommand>, ApplicationContextAware {

    @Override
    public List<DomainEvent> process(SysPostDomain domain, SysPostRestoreCommand command) {
        if (domain.getId() == null) {
            throw new PostNotFoundException(command.getEntityId());
        }
        SysPostRestoredEvent restored = new SysPostRestoredEvent();
        restored.setEventId(IdTemp.generateId());
        restored.setEntityId(domain.getId().value());
        restored.setEventTime(LocalDateTime.now());
        restored.setEventType(restored.getClass().getSimpleName());
        restored.setSequenceNo(domain.nextSequenceNo());
        return List.of(restored);
    }

    @Override
    public void setApplicationContext(@NonNull ApplicationContext applicationContext) throws BeansException {
        CommandProcessorRegister.registerCommandProcessor(SysPostRestoreCommand.class, this);
    }
}
