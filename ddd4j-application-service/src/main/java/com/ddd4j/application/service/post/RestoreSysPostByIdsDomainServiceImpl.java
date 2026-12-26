package com.ddd4j.application.service.post;

import com.ddd4j.domain.CommandProcessor;
import com.ddd4j.domain.CommandProcessorRegister;
import com.ddd4j.domain.DomainEvent;
import com.ddd4j.domain.event.EventPublisher;
import com.ddd4j.domain.event.EventTable;
import com.ddd4j.domain.post.EventSysPostDomainRepository;
import com.ddd4j.domain.post.PostId;
import com.ddd4j.domain.post.RestoreSysPostByIdsDomainService;
import com.ddd4j.domain.post.SysPostDomain;
import com.ddd4j.domain.post.commands.SysPostRestoreCommand;
import com.ddd4j.domain.post.exception.PostNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.ReactiveTransactionManager;
import org.springframework.transaction.reactive.TransactionalOperator;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import java.util.List;
import java.util.Objects;

@Component
@RequiredArgsConstructor
public class RestoreSysPostByIdsDomainServiceImpl implements RestoreSysPostByIdsDomainService {

    private final EventSysPostDomainRepository eventSysPostDomainRepository;

    private final EventPublisher eventPublisher;

    private final ReactiveTransactionManager transactionManager;

    @Override
    public Mono<Void> restoreByIds(List<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return Mono.empty();
        }
        return transactionalOperator().transactional(
                Flux.fromIterable(ids)
                        .filter(Objects::nonNull)
                        .distinct()
                        .concatMap(id -> eventSysPostDomainRepository.load(new PostId(id))
                                .switchIfEmpty(Mono.error(new PostNotFoundException(id)))
                                .flatMap(domain -> {
                                    SysPostRestoreCommand command = new SysPostRestoreCommand();
                                    command.setEntityId(id);
                                    CommandProcessor<SysPostDomain, SysPostRestoreCommand> processor =
                                            CommandProcessorRegister.mappingCommandProcessor(command);
                                    List<DomainEvent> events = processor.process(domain, command);
                                    for (DomainEvent event : events) {
                                        domain.apply(event);
                                    }
                                    return eventSysPostDomainRepository.save(domain);
                                }))
                        .then());
    }

    private TransactionalOperator transactionalOperator() {
        return TransactionalOperator.create(transactionManager);
    }
}
