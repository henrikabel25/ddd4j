package com.ddd4j.application.service.auth.processor;

import com.ddd4j.domain.CommandProcessor;
import com.ddd4j.domain.CommandProcessorRegister;
import com.ddd4j.domain.DomainEvent;
import com.ddd4j.domain.event.ActionDomainEvent;
import com.ddd4j.domain.permissionColumn.PermissionColumnRuleBasicInfo;
import com.ddd4j.domain.permissionColumn.PermissionColumnRuleDomain;
import com.ddd4j.domain.permissionColumn.commands.PermissionColumnRuleEventCommand;
import com.ddd4j.domain.permissionColumn.event.PermissionColumnRuleEvent;
import com.ddd4j.domain.util.IdTemp;
import lombok.NonNull;
import org.springframework.beans.BeansException;
import org.springframework.context.ApplicationContext;
import org.springframework.context.ApplicationContextAware;
import org.springframework.stereotype.Component;
import java.time.LocalDateTime;
import java.util.List;

@Component
public class PermissionColumnRuleEventCommandProcessor implements CommandProcessor<PermissionColumnRuleDomain, PermissionColumnRuleEventCommand>, ApplicationContextAware {

    @Override
    public List<DomainEvent> process(PermissionColumnRuleDomain domain, PermissionColumnRuleEventCommand command) {
        String action = command.getEventAction() == null ? ActionDomainEvent.CREATED : command.getEventAction();
        Long entityId = ActionDomainEvent.CREATED.equals(action)
                ? IdTemp.generateId()
                : domain.getPermissionColumnRuleId() != null ? domain.getPermissionColumnRuleId().value()
                : command.getEntityId() != null ? command.getEntityId() : command.getId();
        if (ActionDomainEvent.CREATED.equals(action)) {
            command.setEntityId(entityId);
            command.setId(entityId);
        }
        PermissionColumnRuleEvent event = new PermissionColumnRuleEvent();
        event.setAction(action);
        if (ActionDomainEvent.CREATED.equals(action) || ActionDomainEvent.UPDATED.equals(action)) {
            PermissionColumnRuleBasicInfo info = PermissionColumnRuleBasicInfo.of(command.getTargetClass(),
                    command.getAction(), command.getRoleIds(), command.getDeptIds(), command.getDeptTreeIds(),
                    command.getPostIds(), command.getUserIds(), command.getExcludedFields());
            event.setTargetClass(info.targetClass());
            event.setRuleAction(info.action().name());
            event.setRoleIds(info.roleIds());
            event.setDeptIds(info.deptIds());
            event.setDeptTreeIds(info.deptTreeIds());
            event.setPostIds(info.postIds());
            event.setUserIds(info.userIds());
            event.setExcludedFields(info.excludedFieldNames());
            event.setMenuId(command.getMenuId() != null ? command.getMenuId() : domain.getMenuId());
            event.setDeleteStatus(domain.getDeleteStatus() != null ? domain.getDeleteStatus() : Boolean.FALSE);
        } else {
            PermissionColumnRuleBasicInfo info = domain.getPermissionColumnRuleBasicInfo();
            if (info == null) {
                throw new IllegalArgumentException("permission column rule not found: " + entityId);
            }
            event.setTargetClass(info.targetClass());
            event.setRuleAction(info.action().name());
            event.setRoleIds(info.roleIds());
            event.setDeptIds(info.deptIds());
            event.setDeptTreeIds(info.deptTreeIds());
            event.setPostIds(info.postIds());
            event.setUserIds(info.userIds());
            event.setExcludedFields(info.excludedFieldNames());
            event.setMenuId(domain.getMenuId());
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
        CommandProcessorRegister.registerCommandProcessor(PermissionColumnRuleEventCommand.class, this);
    }
}
