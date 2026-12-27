package com.ddd4j.application.service.auth.processor;

import com.ddd4j.domain.CommandProcessor;
import com.ddd4j.domain.CommandProcessorRegister;
import com.ddd4j.domain.DomainEvent;
import com.ddd4j.domain.dept.exception.DeptIdNullException;
import com.ddd4j.domain.event.ActionDomainEvent;
import com.ddd4j.domain.user.Account;
import com.ddd4j.domain.user.ExtendInfo;
import com.ddd4j.domain.user.Password;
import com.ddd4j.domain.user.SysUserDomain;
import com.ddd4j.domain.user.Username;
import com.ddd4j.domain.user.commands.SysUserEventCommand;
import com.ddd4j.domain.user.event.SysUserEvent;
import com.ddd4j.domain.user.exception.UserNotFoundException;
import com.ddd4j.domain.util.IdTemp;
import lombok.NonNull;
import org.springframework.beans.BeansException;
import org.springframework.context.ApplicationContext;
import org.springframework.context.ApplicationContextAware;
import org.springframework.stereotype.Component;
import org.springframework.util.ObjectUtils;
import java.time.LocalDateTime;
import java.util.List;

@Component
public class SysUserEventCommandProcessor implements CommandProcessor<SysUserDomain, SysUserEventCommand>, ApplicationContextAware {

    @Override
    public List<DomainEvent> process(SysUserDomain domain, SysUserEventCommand command) {
        String action = command.getEventAction() == null ? ActionDomainEvent.CREATED : command.getEventAction();
        Long entityId = resolveEntityId(domain, command, action);
        SysUserEvent event = new SysUserEvent();
        event.setAction(action);
        if (ActionDomainEvent.CREATED.equals(action) || ActionDomainEvent.UPDATED.equals(action)) {
            new Username(command.getUsername());
            new Password(command.getPassword());
            if (ObjectUtils.isEmpty(command.getDeptId())) {
                throw new DeptIdNullException();
            }
            event.setUsername(command.getUsername());
            event.setPassword(command.getPassword());
            event.setPhone(command.getPhone());
            event.setAvatar(command.getAvatar());
            event.setEmail(command.getEmail());
            event.setSex(command.getSex());
            event.setLockStatus(command.getLockStatus());
            event.setDeptId(command.getDeptId());
            event.setDeleteStatus(domain.getDeleteStatus() != null ? domain.getDeleteStatus() : Boolean.FALSE);
        } else {
            Account account = domain.getAccount();
            ExtendInfo extendInfo = domain.getExtendInfo();
            if (account == null) {
                throw new UserNotFoundException(entityId);
            }
            event.setUsername(account.getUsername().value());
            event.setPassword(account.getPassword().value());
            event.setPhone(account.getPhone());
            event.setEmail(account.getEmail());
            event.setLockStatus(account.getLockStatus());
            event.setAvatar(extendInfo == null ? null : extendInfo.getAvatar());
            event.setSex(extendInfo == null ? null : extendInfo.getSex());
            event.setDeptId(domain.getDeptId());
            event.setDeleteStatus(ActionDomainEvent.DELETED.equals(action) ? Boolean.TRUE
                    : ActionDomainEvent.RESTORED.equals(action) ? Boolean.FALSE
                    : domain.getDeleteStatus() != null ? domain.getDeleteStatus() : Boolean.FALSE);
        }
        fill(event, command, entityId, domain.nextSequenceNo());
        return List.of(event);
    }

    private Long resolveEntityId(SysUserDomain domain, SysUserEventCommand command, String action) {
        if (ActionDomainEvent.CREATED.equals(action)) {
            long id = IdTemp.generateId();
            command.setEntityId(id);
            command.setId(id);
            return id;
        }
        Long id = domain.getUserId() != null ? domain.getUserId().value()
                : command.getEntityId() != null ? command.getEntityId() : command.getId();
        if (id == null) {
            throw new UserNotFoundException(command.getId());
        }
        return id;
    }

    private void fill(SysUserEvent event, SysUserEventCommand command, Long entityId, Long sequenceNo) {
        event.setEventId(IdTemp.generateId());
        event.setEntityId(entityId);
        event.setEventTime(LocalDateTime.now());
        event.setEventType(event.getClass().getSimpleName());
        event.setSequenceNo(sequenceNo);
        event.setRequestId(command.getRequestId());
    }

    @Override
    public void setApplicationContext(@NonNull ApplicationContext applicationContext) throws BeansException {
        CommandProcessorRegister.registerCommandProcessor(SysUserEventCommand.class, this);
    }
}
