package com.ddd4j.application.service.auth.processor;

import com.ddd4j.domain.CommandProcessor;
import com.ddd4j.domain.CommandProcessorRegister;
import com.ddd4j.domain.DomainEvent;
import com.ddd4j.domain.event.ActionDomainEvent;
import com.ddd4j.domain.user.SysUserPostDomain;
import com.ddd4j.domain.user.UserPostInfo;
import com.ddd4j.domain.user.commands.SysUserPostEventCommand;
import com.ddd4j.domain.user.event.SysUserPostEvent;
import com.ddd4j.domain.util.IdTemp;
import lombok.NonNull;
import org.springframework.beans.BeansException;
import org.springframework.context.ApplicationContext;
import org.springframework.context.ApplicationContextAware;
import org.springframework.stereotype.Component;
import java.time.LocalDateTime;
import java.util.List;

@Component
public class SysUserPostEventCommandProcessor implements CommandProcessor<SysUserPostDomain, SysUserPostEventCommand>, ApplicationContextAware {

    @Override
    public List<DomainEvent> process(SysUserPostDomain domain, SysUserPostEventCommand command) {
        String action = command.getEventAction() == null ? ActionDomainEvent.CREATED : command.getEventAction();
        Long entityId = ActionDomainEvent.CREATED.equals(action)
                ? IdTemp.generateId()
                : domain.getId() != null ? domain.getId().value()
                : command.getEntityId() != null ? command.getEntityId() : command.getId();
        if (ActionDomainEvent.CREATED.equals(action)) {
            command.setEntityId(entityId);
            command.setId(entityId);
        }
        SysUserPostEvent event = new SysUserPostEvent();
        event.setAction(action);
        if (ActionDomainEvent.CREATED.equals(action) || ActionDomainEvent.UPDATED.equals(action)) {
            UserPostInfo info = new UserPostInfo(command.getUserId(), command.getPostId());
            event.setUserId(info.userId());
            event.setPostId(info.postId());
            event.setDeleteStatus(domain.getDeleteStatus() != null ? domain.getDeleteStatus() : Boolean.FALSE);
        } else {
            UserPostInfo info = domain.getUserPostInfo();
            event.setUserId(info == null ? null : info.userId());
            event.setPostId(info == null ? null : info.postId());
            event.setDeleteStatus(ActionDomainEvent.DELETED.equals(action) ? Boolean.TRUE
                    : ActionDomainEvent.RESTORED.equals(action) ? Boolean.FALSE
                    : domain.getDeleteStatus() != null ? domain.getDeleteStatus() : Boolean.FALSE);
        }
        event.setEventId(IdTemp.generateId());
        event.setEntityId(entityId);
        event.setEventTime(LocalDateTime.now());
        event.setEventType(event.getClass().getSimpleName());
        event.setSequenceNo(domain.nextSequenceNo());
        event.setRequestId(command.getRequestId());
        return List.of(event);
    }

    @Override
    public void setApplicationContext(@NonNull ApplicationContext applicationContext) throws BeansException {
        CommandProcessorRegister.registerCommandProcessor(SysUserPostEventCommand.class, this);
    }
}
