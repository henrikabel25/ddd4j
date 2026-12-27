package com.ddd4j.application.service.auth.processor;

import com.ddd4j.domain.CommandProcessor;
import com.ddd4j.domain.CommandProcessorRegister;
import com.ddd4j.domain.DomainEvent;
import com.ddd4j.domain.event.ActionDomainEvent;
import com.ddd4j.domain.role.RoleBasicInfo;
import com.ddd4j.domain.role.RoleExtendInfo;
import com.ddd4j.domain.role.SysRoleDomain;
import com.ddd4j.domain.role.commands.SysRoleEventCommand;
import com.ddd4j.domain.role.event.SysRoleEvent;
import com.ddd4j.domain.util.IdTemp;
import lombok.NonNull;
import org.springframework.beans.BeansException;
import org.springframework.context.ApplicationContext;
import org.springframework.context.ApplicationContextAware;
import org.springframework.stereotype.Component;
import java.time.LocalDateTime;
import java.util.List;

@Component
public class SysRoleEventCommandProcessor implements CommandProcessor<SysRoleDomain, SysRoleEventCommand>, ApplicationContextAware {

    @Override
    public List<DomainEvent> process(SysRoleDomain domain, SysRoleEventCommand command) {
        String action = command.getEventAction() == null ? ActionDomainEvent.CREATED : command.getEventAction();
        Long entityId = ActionDomainEvent.CREATED.equals(action)
                ? IdTemp.generateId()
                : domain.getRoleId() != null ? domain.getRoleId().value()
                : command.getEntityId() != null ? command.getEntityId() : command.getId();
        if (ActionDomainEvent.CREATED.equals(action)) {
            command.setEntityId(entityId);
            command.setId(entityId);
        }
        SysRoleEvent event = new SysRoleEvent();
        event.setAction(action);
        if (ActionDomainEvent.CREATED.equals(action) || ActionDomainEvent.UPDATED.equals(action)) {
            Boolean owner = ActionDomainEvent.CREATED.equals(action) ? Boolean.FALSE
                    : command.getRoleOwner() != null ? command.getRoleOwner()
                    : domain.getRoleBasicInfo() != null && domain.getRoleBasicInfo().roleOwner() != null
                    ? domain.getRoleBasicInfo().roleOwner() : Boolean.FALSE;
            RoleBasicInfo basicInfo = new RoleBasicInfo(command.getRoleName(), command.getRoleCode(), owner);
            RoleExtendInfo extendInfo = new RoleExtendInfo(command.getRoleDesc(), command.getRoleStatus());
            event.setRoleName(basicInfo.roleName());
            event.setRoleCode(basicInfo.roleCode());
            event.setRoleOwner(basicInfo.roleOwner());
            event.setRoleDesc(extendInfo.roleDesc());
            event.setRoleStatus(extendInfo.roleStatus());
            event.setDeptId(command.getDeptId());
            event.setDeleteStatus(domain.getDeleteStatus() != null ? domain.getDeleteStatus() : Boolean.FALSE);
        } else {
            RoleBasicInfo basicInfo = domain.getRoleBasicInfo();
            RoleExtendInfo extendInfo = domain.getRoleExtendInfo();
            if (basicInfo == null) {
                throw new IllegalArgumentException("role not found: " + entityId);
            }
            event.setRoleName(basicInfo.roleName());
            event.setRoleCode(basicInfo.roleCode());
            event.setRoleOwner(basicInfo.roleOwner());
            event.setRoleDesc(extendInfo == null ? null : extendInfo.roleDesc());
            event.setRoleStatus(extendInfo == null ? null : extendInfo.roleStatus());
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
        CommandProcessorRegister.registerCommandProcessor(SysRoleEventCommand.class, this);
    }
}
