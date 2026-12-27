package com.ddd4j.application.service.user;

import com.ddd4j.application.service.common.WriteLookupQuerySupport;
import com.ddd4j.domain.CommandProcessor;
import com.ddd4j.domain.CommandProcessorRegister;
import com.ddd4j.domain.DomainEvent;
import com.ddd4j.domain.user.commands.SysUserPostEventCommand;
import com.ddd4j.application.service.user.dto.SysUserPostCommand;
import com.ddd4j.domain.event.ActionDomainEvent;
import com.ddd4j.domain.user.*;
import com.ddd4j.infrastructure.cache.util.ReactiveRedisCacheHelper;
import com.ddd4j.infrastructure.persistence.EventSourcedAggregateStore;
import com.ddd4j.infrastructure.persistence.r2dbc.SysUserPostRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import java.util.List;

@Service
@RequiredArgsConstructor
public class SysUserPostApplicationService {

    private final SysUserPostDomainRepository sysUserPostDomainRepository;

    private final SysUserPostRepository sysUserPostRepository;

    private final SysUserPostDomainFactory sysUserPostDomainFactory;

    private final WipeSysUserPostByIdsDomainService wipeSysUserPostByIdsDomainService;

    private final DeleteSysUserPostByIdsDomainService deleteSysUserPostByIdsDomainService;

    private final RestoreSysUserPostByIdsDomainService restoreSysUserPostByIdsDomainService;

    private final ReactiveRedisCacheHelper reactiveRedisCacheHelper;

    @Autowired(required = false)
    private EventSourcedAggregateStore eventSourcedAggregateStore;

    @Autowired(required = false)
    private WriteLookupQuerySupport writeLookupQuerySupport;

    public Mono<Void> batchSave(Long userId, List<Long> postIds) {
        if (eventSourcedAggregateStore == null) {
            return sysUserPostRepository.deleteByUserId(userId)
                    .thenMany(Flux.fromIterable(postIds))
                    .flatMap(postId -> {
                        UserPostInfo info = new UserPostInfo(userId, postId);
                        SysUserPostDomain domain = sysUserPostDomainFactory.newInstance(info);
                        domain.create();
                        return sysUserPostDomainRepository.save(domain);
                    })
                    .then(invalidateSubjectLinkCaches());
        }
        return writeLookupQuerySupport.userPostsByUser(userId)
                .flatMapMany(Flux::fromIterable)
                .filter(domain -> domain.getUserPostInfo() != null && userId.equals(domain.getUserPostInfo().userId()))
                .concatMap(domain -> {
                    SysUserPostEventCommand command = new SysUserPostEventCommand();
                    command.setEventAction(ActionDomainEvent.WIPED);
                    command.setEntityId(domain.getId().value());
                    command.setId(domain.getId().value());
                    CommandProcessor<SysUserPostDomain, SysUserPostEventCommand> processor =
                            CommandProcessorRegister.mappingCommandProcessor(command);
                    List<DomainEvent> events = processor.process(domain, command);
                    for (DomainEvent event : events) {
                        domain.apply(event);
                    }
                    return sysUserPostDomainRepository.save(domain);
                })
                .thenMany(Flux.fromIterable(postIds == null ? List.<Long>of() : postIds)
                        .concatMap(postId -> {
                            UserPostInfo info = new UserPostInfo(userId, postId);
                            SysUserPostDomain domain = sysUserPostDomainFactory.newInstance(info);
                            SysUserPostEventCommand command = new SysUserPostEventCommand();
                            command.setEventAction(ActionDomainEvent.CREATED);
                            command.setUserId(userId);
                            command.setPostId(postId);
                            CommandProcessor<SysUserPostDomain, SysUserPostEventCommand> processor =
                                    CommandProcessorRegister.mappingCommandProcessor(command);
                            List<DomainEvent> events = processor.process(domain, command);
                            for (DomainEvent event : events) {
                                domain.apply(event);
                            }
                            return sysUserPostDomainRepository.save(domain);
                        }))
                .then(invalidateSubjectLinkCaches());
    }

    private Mono<Void> invalidateSubjectLinkCaches() {
        return reactiveRedisCacheHelper.deleteCache("col:scope:*").onErrorResume(e -> Mono.empty())
                .then(reactiveRedisCacheHelper.deleteCache("row:scope:*").onErrorResume(e -> Mono.empty()));
    }

    public Mono<Void> delete(List<Long> ids) {
        return deleteSysUserPostByIdsDomainService.deleteByIds(ids);
    }

    public Mono<Void> wipe(List<Long> ids) {
        return wipeSysUserPostByIdsDomainService.wipeByIds(ids);
    }

    public Mono<Void> restore(List<Long> ids) {
        return restoreSysUserPostByIdsDomainService.restoreByIds(ids);
    }
}
