package com.ddd4j.application.service.request.processor;

import com.ddd4j.domain.CommandProcessor;
import com.ddd4j.domain.CommandProcessorRegister;
import com.ddd4j.domain.DomainEvent;
import com.ddd4j.domain.request.RequestIdDomain;
import com.ddd4j.domain.request.commands.RequestIdUseCommand;
import com.ddd4j.domain.request.event.RequestIdUsedEvent;
import com.ddd4j.domain.request.exception.RequestIdNullException;
import com.ddd4j.domain.util.IdTemp;
import lombok.NonNull;
import org.springframework.beans.BeansException;
import org.springframework.context.ApplicationContext;
import org.springframework.context.ApplicationContextAware;
import org.springframework.stereotype.Component;
import java.time.LocalDateTime;
import java.util.List;

@Component
public class RequestIdUseCommandProcessor implements CommandProcessor<RequestIdDomain, RequestIdUseCommand>, ApplicationContextAware {

    @Override
    public List<DomainEvent> process(RequestIdDomain domain, RequestIdUseCommand command) {
        Long requestId = command.getEntityId();
        if (requestId == null) {
            throw new RequestIdNullException();
        }
        RequestIdUsedEvent used = new RequestIdUsedEvent();
        used.setEventId(IdTemp.generateId());
        used.setEntityId(requestId);
        used.setEventTime(LocalDateTime.now());
        used.setEventType(used.getClass().getSimpleName());
        used.setSequenceNo(domain.nextSequenceNo());
        used.setUsedApi(command.getUsedApi());
        used.setRepeatCount(0L);
        used.setCreateBy(command.getCreateBy());
        used.setCreateTime(command.getCreateTime());
        return List.of(used);
    }

    @Override
    public void setApplicationContext(@NonNull ApplicationContext applicationContext) throws BeansException {
        CommandProcessorRegister.registerCommandProcessor(RequestIdUseCommand.class, this);
    }
}
