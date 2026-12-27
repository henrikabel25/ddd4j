package com.ddd4j.application.service.post.processor;

import com.ddd4j.domain.CommandProcessor;
import com.ddd4j.domain.CommandProcessorRegister;
import com.ddd4j.domain.DomainEvent;
import com.ddd4j.domain.post.PostBasicInfo;
import com.ddd4j.domain.post.PostExtendInfo;
import com.ddd4j.domain.post.SysPostDomain;
import com.ddd4j.domain.post.commands.SysPostCreateCommand;
import com.ddd4j.domain.post.event.SysPostCreatedEvent;
import com.ddd4j.domain.post.exception.PostCodeTooLongException;
import com.ddd4j.domain.post.exception.PostNameTooLongException;
import com.ddd4j.domain.util.IdTemp;
import lombok.NonNull;
import org.springframework.beans.BeansException;
import org.springframework.context.ApplicationContext;
import org.springframework.context.ApplicationContextAware;
import org.springframework.stereotype.Component;
import java.time.LocalDateTime;
import java.util.List;

@Component
public class SysPostCreateCommandProcessor implements CommandProcessor<SysPostDomain, SysPostCreateCommand>, ApplicationContextAware {

    @Override
    public List<DomainEvent> process(SysPostDomain domain, SysPostCreateCommand command) {
        PostBasicInfo basicInfo = new PostBasicInfo(command.getPostCode(), command.getPostName());
        PostExtendInfo extendInfo = new PostExtendInfo(command.getParentId(), command.getSortOrder(), command.getPostStatus());
        validate(basicInfo);

        long entityId = IdTemp.generateId();
        SysPostCreatedEvent created = new SysPostCreatedEvent();
        created.setEventId(IdTemp.generateId());
        created.setEntityId(entityId);
        created.setEventTime(LocalDateTime.now());
        created.setEventType(created.getClass().getSimpleName());
        created.setSequenceNo(domain.nextSequenceNo());
        created.setRequestId(command.getRequestId());
        created.setPostCode(basicInfo.postCode());
        created.setPostName(basicInfo.postName());
        created.setParentId(extendInfo.parentId());
        created.setSortOrder(extendInfo.sortOrder());
        created.setPostStatus(extendInfo.postStatus());
        created.setDeleteStatus(false);
        command.setEntityId(entityId);
        return List.of(created);
    }

    @Override
    public void setApplicationContext(@NonNull ApplicationContext applicationContext) throws BeansException {
        CommandProcessorRegister.registerCommandProcessor(SysPostCreateCommand.class, this);
    }

    private void validate(PostBasicInfo basicInfo) {
        if (basicInfo.postCode().length() > 64) {
            throw new PostCodeTooLongException(64);
        }
        if (basicInfo.postName().length() > 128) {
            throw new PostNameTooLongException(128);
        }
    }
}
