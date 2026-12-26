package com.ddd4j.application.service.post;

import com.ddd4j.application.service.post.dto.SysPostCommand;
import com.ddd4j.application.service.request.RequestIdApplicationService;
import com.ddd4j.domain.CommandProcessor;
import com.ddd4j.domain.CommandProcessorRegister;
import com.ddd4j.domain.DomainEvent;
import com.ddd4j.domain.event.EventPublisher;
import com.ddd4j.domain.event.EventTable;
import com.ddd4j.domain.post.DeleteSysPostByIdsDomainService;
import com.ddd4j.domain.post.EventSysPostDomainRepository;
import com.ddd4j.domain.post.PostId;
import com.ddd4j.domain.post.RestoreSysPostByIdsDomainService;
import com.ddd4j.domain.post.SysPostDomain;
import com.ddd4j.domain.post.SysPostFactory;
import com.ddd4j.domain.post.WipeSysPostByIdsDomainService;
import com.ddd4j.domain.post.commands.SysPostCreateCommand;
import com.ddd4j.domain.post.commands.SysPostUpdateCommand;
import com.ddd4j.domain.post.exception.PostNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.ReactiveTransactionManager;
import org.springframework.transaction.reactive.TransactionalOperator;
import reactor.core.publisher.Mono;
import java.util.List;

@Service
@RequiredArgsConstructor
public class SysPostApplicationService {

    private static final String CREATE_API = "/sys/post/create";

    private final EventSysPostDomainRepository eventSysPostDomainRepository;

    private final EventPublisher eventPublisher;

    private final RequestIdApplicationService requestIdApplicationService;

    private final DeleteSysPostByIdsDomainService deleteSysPostByIdsDomainService;

    private final WipeSysPostByIdsDomainService wipeSysPostByIdsDomainService;

    private final RestoreSysPostByIdsDomainService restoreSysPostByIdsDomainService;

    private final ReactiveTransactionManager transactionManager;

    private final SysPostFactory sysPostFactory = new SysPostFactory();

    public Mono<Long> create(SysPostCreateCommand command) {
        Long requestId = command == null ? null : command.getRequestId();
        return requestIdApplicationService.execute(requestId, CREATE_API, () -> createPost(command));
    }

    private Mono<Long> createPost(SysPostCreateCommand command) {
        SysPostDomain postDomain = sysPostFactory.newInstance();
        CommandProcessor<SysPostDomain, SysPostCreateCommand> postProcessor =
                CommandProcessorRegister.mappingCommandProcessor(command);
        List<DomainEvent> postEvents = postProcessor.process(postDomain, command);
        for (DomainEvent event : postEvents) {
            postDomain.apply(event);
        }
        Long postId = postDomain.getId().value();
        return transactionalOperator().transactional(
                eventSysPostDomainRepository.save(postDomain).thenReturn(postId));
    }

    public Mono<Void> update(SysPostCommand command) {
        if (command == null || command.getId() == null) {
            return Mono.error(new PostNotFoundException(command == null ? null : command.getId()));
        }
        return transactionalOperator().transactional(loadPost(command.getId()).flatMap(domain -> {
            SysPostUpdateCommand updateCommand = new SysPostUpdateCommand();
            updateCommand.setEntityId(domain.getId().value());
            updateCommand.setPostCode(command.getPostCode());
            updateCommand.setPostName(command.getPostName());
            updateCommand.setParentId(command.getParentId());
            updateCommand.setSortOrder(command.getSortOrder());
            updateCommand.setPostStatus(command.getPostStatus());

            CommandProcessor<SysPostDomain, SysPostUpdateCommand> processor =
                    CommandProcessorRegister.mappingCommandProcessor(updateCommand);
            List<DomainEvent> events = processor.process(domain, updateCommand);
            for (DomainEvent event : events) {
                domain.apply(event);
            }
            return eventSysPostDomainRepository.save(domain).then();
        }));
    }

    public Mono<Void> delete(List<Long> ids) {
        return deleteSysPostByIdsDomainService.deleteByIds(ids);
    }

    public Mono<Void> wipe(List<Long> ids) {
        return wipeSysPostByIdsDomainService.wipeByIds(ids);
    }

    public Mono<Void> restore(List<Long> ids) {
        return restoreSysPostByIdsDomainService.restoreByIds(ids);
    }

    private Mono<SysPostDomain> loadPost(Long id) {
        return eventSysPostDomainRepository.load(new PostId(id))
                .switchIfEmpty(Mono.error(new PostNotFoundException(id)));
    }

    private TransactionalOperator transactionalOperator() {
        return TransactionalOperator.create(transactionManager);
    }
}
