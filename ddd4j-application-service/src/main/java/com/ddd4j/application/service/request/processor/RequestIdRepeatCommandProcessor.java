package com.ddd4j.application.service.request.processor;

import com.ddd4j.domain.CommandProcessor;
import com.ddd4j.domain.CommandProcessorRegister;
import com.ddd4j.domain.DomainEvent;
import com.ddd4j.domain.request.RequestIdDomain;
import com.ddd4j.domain.request.commands.RequestIdRepeatCommand;
import com.ddd4j.domain.request.event.RequestIdRepeatedEvent;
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
public class RequestIdRepeatCommandProcessor implements CommandProcessor<RequestIdDomain, RequestIdRepeatCommand>, ApplicationContextAware {

    @Override
    public List<DomainEvent> process(RequestIdDomain domain, RequestIdRepeatCommand command) {
        Long requestId = domain.getId() != null ? domain.getId().value() : command.getEntityId();
        if (requestId == null) {
            throw new RequestIdNullException();
        }
        RequestIdRepeatedEvent repeated = new RequestIdRepeatedEvent();
        repeated.setEventId(IdTemp.generateId());
        repeated.setEntityId(requestId);
        repeated.setEventTime(LocalDateTime.now());
        repeated.setEventType(repeated.getClass().getSimpleName());
        repeated.setSequenceNo(domain.nextSequenceNo());
        repeated.setAttemptedApi(command.getAttemptedApi());
        repeated.setRepeatCount((domain.getRepeatCount() == null ? 0L : domain.getRepeatCount()) + 1);
        return List.of(repeated);
    }

    @Override
    public void setApplicationContext(@NonNull ApplicationContext applicationContext) throws BeansException {
        CommandProcessorRegister.registerCommandProcessor(RequestIdRepeatCommand.class, this);
    }
}
