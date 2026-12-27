package com.ddd4j.application.service.auth.processor;

import com.ddd4j.domain.CommandProcessor;
import com.ddd4j.domain.CommandProcessorRegister;
import com.ddd4j.domain.DomainEvent;
import com.ddd4j.domain.event.ActionDomainEvent;
import com.ddd4j.domain.permissionRow.PermissionRowBasicInfo;
import com.ddd4j.domain.permissionRow.PermissionRowDomain;
import com.ddd4j.domain.permissionRow.commands.PermissionRowEventCommand;
import com.ddd4j.domain.permissionRow.event.PermissionRowEvent;
import com.ddd4j.domain.util.IdTemp;
import lombok.NonNull;
import org.springframework.beans.BeansException;
import org.springframework.context.ApplicationContext;
import org.springframework.context.ApplicationContextAware;
import org.springframework.stereotype.Component;
import java.time.LocalDateTime;
import java.util.List;

@Component
public class PermissionRowEventCommandProcessor implements CommandProcessor<PermissionRowDomain, PermissionRowEventCommand>, ApplicationContextAware {

    @Override
    public List<DomainEvent> process(PermissionRowDomain domain, PermissionRowEventCommand command) {
        String action = command.getEventAction() == null ? ActionDomainEvent.CREATED : command.getEventAction();
        Long entityId = ActionDomainEvent.CREATED.equals(action)
                ? IdTemp.generateId()
                : domain.getPermissionRowId() != null ? domain.getPermissionRowId().value()
                : command.getEntityId() != null ? command.getEntityId() : command.getId();
        if (ActionDomainEvent.CREATED.equals(action)) {
            command.setEntityId(entityId);
            command.setId(entityId);
        }
        PermissionRowEvent event = new PermissionRowEvent();
        event.setAction(action);
        if (ActionDomainEvent.CREATED.equals(action) || ActionDomainEvent.UPDATED.equals(action)) {
            PermissionRowBasicInfo info = new PermissionRowBasicInfo(command.getRoleId(), command.getMenuId(),
                    command.getDeptIds(), command.getDeptTreeIds(), command.getPostIds(), command.getUserIds());
            event.setRoleId(info.roleId());
            event.setMenuId(info.menuId());
            event.setDeptIds(info.deptIds());
            event.setDeptTreeIds(info.deptTreeIds());
            event.setPostIds(info.postIds());
            event.setUserIds(info.userIds());
            event.setDeleteStatus(domain.getDeleteStatus() != null ? domain.getDeleteStatus() : Boolean.FALSE);
        } else {
            PermissionRowBasicInfo info = domain.getPermissionRowBasicInfo();
            if (info == null) {
                throw new IllegalArgumentException("permission row not found: " + entityId);
            }
            event.setRoleId(info.roleId());
            event.setMenuId(info.menuId());
            event.setDeptIds(info.deptIds());
            event.setDeptTreeIds(info.deptTreeIds());
            event.setPostIds(info.postIds());
            event.setUserIds(info.userIds());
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
        CommandProcessorRegister.registerCommandProcessor(PermissionRowEventCommand.class, this);
    }
}
