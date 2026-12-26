package com.ddd4j.application.service.post;

import com.ddd4j.application.service.common.WriteLookupQuerySupport;
import com.ddd4j.application.service.permissionColumn.PermissionColumnRuleApplicationService;
import com.ddd4j.domain.CommandProcessor;
import com.ddd4j.domain.CommandProcessorRegister;
import com.ddd4j.domain.DomainEvent;
import com.ddd4j.domain.event.EventPublisher;
import com.ddd4j.domain.event.EventTable;
import com.ddd4j.domain.post.DeleteSysPostByIdsDomainService;
import com.ddd4j.domain.post.EventSysPostDomainRepository;
import com.ddd4j.domain.post.PostId;
import com.ddd4j.domain.post.SysPostDomain;
import com.ddd4j.domain.post.commands.SysPostDeleteCommand;
import com.ddd4j.domain.post.exception.PostNotFoundException;
import com.ddd4j.domain.util.ReactiveTreeUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.transaction.ReactiveTransactionManager;
import org.springframework.transaction.reactive.TransactionalOperator;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import java.util.List;
import java.util.Objects;

@Component
@RequiredArgsConstructor
public class DeleteSysPostByIdsDomainServiceImpl implements DeleteSysPostByIdsDomainService {

    private final EventSysPostDomainRepository eventSysPostDomainRepository;

    private final EventPublisher eventPublisher;

    private final PermissionColumnRuleApplicationService permissionColumnRuleApplicationService;

    private final ReactiveTransactionManager transactionManager;

    @Autowired(required = false)
    private WriteLookupQuerySupport writeLookupQuerySupport;

    @Override
    public Mono<Void> deleteByIds(List<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return Mono.empty();
        }
        return resolveAllIds(ids).flatMap(allIds -> {
            if (allIds.isEmpty()) {
                return Mono.empty();
            }
            return transactionalOperator().transactional(
                    Flux.fromIterable(allIds)
                            .concatMap(id -> eventSysPostDomainRepository.load(new PostId(id))
                                    .switchIfEmpty(Mono.error(new PostNotFoundException(id)))
                                    .flatMap(domain -> {
                                        SysPostDeleteCommand command = new SysPostDeleteCommand();
                                        command.setEntityId(id);
                                        CommandProcessor<SysPostDomain, SysPostDeleteCommand> processor =
                                                CommandProcessorRegister.mappingCommandProcessor(command);
                                        List<DomainEvent> events = processor.process(domain, command);
                                        for (DomainEvent event : events) {
                                            domain.apply(event);
                                        }
                                        return eventSysPostDomainRepository.save(domain);
                                    }))
                            .then(permissionColumnRuleApplicationService.cascadeRemovePostIds(allIds)));
        });
    }

    private Mono<List<Long>> resolveAllIds(List<Long> ids) {
        if (writeLookupQuerySupport == null) {
            return Mono.error(new IllegalStateException("Write lookup support is unavailable"));
        }
        return Flux.fromIterable(ids.stream().filter(Objects::nonNull).distinct().toList())
                .concatMap(writeLookupQuerySupport::postSubtreeIds)
                .flatMapIterable(list -> list)
                .collectList()
                .map(list -> list.stream().distinct().toList());
    }

    private TransactionalOperator transactionalOperator() {
        return TransactionalOperator.create(transactionManager);
    }
}
