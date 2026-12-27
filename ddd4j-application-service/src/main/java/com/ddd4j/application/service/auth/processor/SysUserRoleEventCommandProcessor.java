package com.ddd4j.application.service.auth.processor;

import com.ddd4j.domain.CommandProcessor;
import com.ddd4j.domain.CommandProcessorRegister;
import com.ddd4j.domain.DomainEvent;
import com.ddd4j.domain.event.ActionDomainEvent;
import com.ddd4j.domain.user.SysUserRoleDomain;
import com.ddd4j.domain.user.commands.SysUserRoleEventCommand;
import com.ddd4j.domain.user.event.SysUserRoleEvent;
import com.ddd4j.domain.util.IdTemp;
import lombok.NonNull;
import org.springframework.beans.BeansException;
import org.springframework.context.ApplicationContext;
import org.springframework.context.ApplicationContextAware;
import org.springframework.stereotype.Component;
import java.time.LocalDateTime;
import java.util.List;

@Component
public class SysUserRoleEventCommandProcessor implements CommandProcessor<SysUserRoleDomain, SysUserRoleEventCommand>, ApplicationContextAware {

    @Override
    public List<DomainEvent> process(SysUserRoleDomain domain, SysUserRoleEventCommand command) {
        String action = command.getEventAction() == null ? ActionDomainEvent.CREATED : command.getEventAction();
        Long entityId = ActionDomainEvent.CREATED.equals(action)
                ? IdTemp.generateId()
                : domain.getUserRoleId() != null ? domain.getUserRoleId().value()
                : command.getEntityId() != null ? command.getEntityId() : command.getId();
        if (ActionDomainEvent.CREATED.equals(action)) {
            command.setEntityId(entityId);
            command.setId(entityId);
        }
        SysUserRoleEvent event = new SysUserRoleEvent();
        event.setAction(action);
        if (ActionDomainEvent.CREATED.equals(action) || ActionDomainEvent.UPDATED.equals(action)) {
            if (command.getUserId() == null || command.getRoleId() == null) {
                throw new IllegalArgumentException("userId and roleId must not be null");
            }
            event.setUserId(command.getUserId());
            event.setRoleId(command.getRoleId());
            event.setDeptId(command.getDeptId());
            event.setDeleteStatus(domain.getDeleteStatus() != null ? domain.getDeleteStatus() : Boolean.FALSE);
        } else {
            event.setUserId(domain.getUserId() == null ? null : domain.getUserId().value());
            event.setRoleId(domain.getRoleId() == null ? null : domain.getRoleId().value());
            event.setDeptId(domain.getDeptId());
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
        CommandProcessorRegister.registerCommandProcessor(SysUserRoleEventCommand.class, this);
    }
}
