package com.ddd4j.application.service.auth.processor;

import com.ddd4j.domain.CommandProcessor;
import com.ddd4j.domain.CommandProcessorRegister;
import com.ddd4j.domain.DomainEvent;
import com.ddd4j.domain.event.ActionDomainEvent;
import com.ddd4j.domain.permissionRow.PermissionScopeDomain;
import com.ddd4j.domain.permissionRow.commands.PermissionScopeEventCommand;
import com.ddd4j.domain.permissionRow.event.PermissionScopeEvent;
import com.ddd4j.domain.util.IdTemp;
import lombok.NonNull;
import org.springframework.beans.BeansException;
import org.springframework.context.ApplicationContext;
import org.springframework.context.ApplicationContextAware;
import org.springframework.stereotype.Component;
import java.time.LocalDateTime;
import java.util.List;

@Component
public class PermissionScopeEventCommandProcessor implements CommandProcessor<PermissionScopeDomain, PermissionScopeEventCommand>, ApplicationContextAware {

    @Override
    public List<DomainEvent> process(PermissionScopeDomain domain, PermissionScopeEventCommand command) {
        String action = command.getEventAction() == null ? ActionDomainEvent.CREATED : command.getEventAction();
        Long entityId = ActionDomainEvent.CREATED.equals(action)
                ? IdTemp.generateId()
                : domain.getPermissionScopeId() != null ? domain.getPermissionScopeId().value()
                : command.getEntityId() != null ? command.getEntityId() : command.getId();
        if (ActionDomainEvent.CREATED.equals(action)) {
            command.setEntityId(entityId);
            command.setId(entityId);
        }
        PermissionScopeEvent event = new PermissionScopeEvent();
        event.setAction(action);
        if (ActionDomainEvent.CREATED.equals(action) || ActionDomainEvent.UPDATED.equals(action)) {
            if (command.getRoleId() == null || command.getTargetClass() == null || command.getTargetClass().isBlank()) {
                throw new IllegalArgumentException("roleId and targetClass are required");
            }
            event.setRoleId(command.getRoleId());
            event.setTargetClass(command.getTargetClass());
            event.setDeptIds(command.getDeptIds());
            event.setDeptTreeIds(command.getDeptTreeIds());
            event.setPostIds(command.getPostIds());
            event.setUserIds(command.getUserIds());
            event.setRoleIds(command.getRoleIds());
            event.setDeleteStatus(domain.getDeleteStatus() != null ? domain.getDeleteStatus() : Boolean.FALSE);
        } else {
            if (domain.getRoleId() == null) {
                throw new IllegalArgumentException("permission scope not found: " + entityId);
            }
            event.setRoleId(domain.getRoleId());
            event.setTargetClass(domain.getTargetClass());
            event.setDeptIds(domain.getDeptIds());
            event.setDeptTreeIds(domain.getDeptTreeIds());
            event.setPostIds(domain.getPostIds());
            event.setUserIds(domain.getUserIds());
            event.setRoleIds(domain.getRoleIds());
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
        CommandProcessorRegister.registerCommandProcessor(PermissionScopeEventCommand.class, this);
    }
}
