package com.ddd4j.application.service.dict;

import com.ddd4j.domain.CommandProcessor;
import com.ddd4j.domain.CommandProcessorRegister;
import com.ddd4j.domain.DomainEvent;
import com.ddd4j.domain.dict.DeleteSysDictByIdDomainService;
import com.ddd4j.domain.dict.DictId;
import com.ddd4j.domain.dict.SysDictDomain;
import com.ddd4j.domain.dict.SysDictDomainRepository;
import com.ddd4j.domain.dict.commands.SysDictDeleteCommand;
import com.ddd4j.domain.event.EventPublisher;
import com.ddd4j.domain.event.EventTable;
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
public class DeleteSysDictByIdDomainServiceImpl implements DeleteSysDictByIdDomainService {

    private final SysDictDomainRepository sysDictDomainRepository;

    private final EventPublisher eventPublisher;

    private final ReactiveTransactionManager transactionManager;

    @Override
    public Mono<Void> deleteByIds(List<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return Mono.empty();
        }
        return transactionalOperator().transactional(
                Flux.fromIterable(ids)
                        .filter(Objects::nonNull)
                        .distinct()
                        .concatMap(id -> sysDictDomainRepository.load(new DictId(id))
                                .flatMap(domain -> {
                                    SysDictDeleteCommand command = new SysDictDeleteCommand();
                                    command.setEntityId(id);
                                    CommandProcessor<SysDictDomain, SysDictDeleteCommand> processor =
                                            CommandProcessorRegister.mappingCommandProcessor(command);
                                    List<DomainEvent> events = processor.process(domain, command);
                                    for (DomainEvent event : events) {
                                        domain.apply(event);
                                    }
                                    return sysDictDomainRepository.save(domain);
                                }))
                        .then());
    }

    private TransactionalOperator transactionalOperator() {
        return TransactionalOperator.create(transactionManager);
    }
}
