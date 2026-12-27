package com.ddd4j.application.service.post.processor;

import com.ddd4j.domain.CommandProcessor;
import com.ddd4j.domain.CommandProcessorRegister;
import com.ddd4j.domain.DomainEvent;
import com.ddd4j.domain.post.PostBasicInfo;
import com.ddd4j.domain.post.PostExtendInfo;
import com.ddd4j.domain.post.SysPostDomain;
import com.ddd4j.domain.post.commands.SysPostUpdateCommand;
import com.ddd4j.domain.post.event.SysPostUpdatedEvent;
import com.ddd4j.domain.post.exception.PostCodeTooLongException;
import com.ddd4j.domain.post.exception.PostNameTooLongException;
import com.ddd4j.domain.post.exception.PostNotFoundException;
import com.ddd4j.domain.util.IdTemp;
import lombok.NonNull;
import org.springframework.beans.BeansException;
import org.springframework.context.ApplicationContext;
import org.springframework.context.ApplicationContextAware;
import org.springframework.stereotype.Component;
import java.time.LocalDateTime;
import java.util.List;

@Component
public class SysPostUpdateCommandProcessor implements CommandProcessor<SysPostDomain, SysPostUpdateCommand>, ApplicationContextAware {

    @Override
    public List<DomainEvent> process(SysPostDomain domain, SysPostUpdateCommand command) {
        if (domain.getId() == null) {
            throw new PostNotFoundException(command.getEntityId());
        }
        PostBasicInfo basicInfo = new PostBasicInfo(command.getPostCode(), command.getPostName());
        PostExtendInfo extendInfo = new PostExtendInfo(command.getParentId(), command.getSortOrder(), command.getPostStatus());
        validate(basicInfo);

        SysPostUpdatedEvent updated = new SysPostUpdatedEvent();
        updated.setEventId(IdTemp.generateId());
        updated.setEntityId(domain.getId().value());
        updated.setEventTime(LocalDateTime.now());
        updated.setEventType(updated.getClass().getSimpleName());
        updated.setSequenceNo(domain.nextSequenceNo());
        updated.setPostCode(basicInfo.postCode());
        updated.setPostName(basicInfo.postName());
        updated.setParentId(extendInfo.parentId());
        updated.setSortOrder(extendInfo.sortOrder());
        updated.setPostStatus(extendInfo.postStatus());
        return List.of(updated);
    }

    @Override
    public void setApplicationContext(@NonNull ApplicationContext applicationContext) throws BeansException {
        CommandProcessorRegister.registerCommandProcessor(SysPostUpdateCommand.class, this);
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
