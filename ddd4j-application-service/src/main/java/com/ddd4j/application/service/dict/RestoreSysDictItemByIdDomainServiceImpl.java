package com.ddd4j.application.service.dict;

import com.ddd4j.domain.CommandProcessor;
import com.ddd4j.domain.CommandProcessorRegister;
import com.ddd4j.domain.DomainEvent;
import com.ddd4j.domain.dict.DictItemId;
import com.ddd4j.domain.dict.RestoreSysDictItemByIdDomainService;
import com.ddd4j.domain.dict.SysDictItemDomain;
import com.ddd4j.domain.dict.SysDictItemDomainRepository;
import com.ddd4j.domain.dict.commands.SysDictItemRestoreCommand;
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
public class RestoreSysDictItemByIdDomainServiceImpl implements RestoreSysDictItemByIdDomainService {

    private final SysDictItemDomainRepository sysDictItemDomainRepository;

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
                        .concatMap(id -> sysDictItemDomainRepository.load(new DictItemId(id))
                                .flatMap(domain -> {
                                    SysDictItemRestoreCommand command = new SysDictItemRestoreCommand();
                                    command.setEntityId(id);
                                    CommandProcessor<SysDictItemDomain, SysDictItemRestoreCommand> processor =
                                            CommandProcessorRegister.mappingCommandProcessor(command);
                                    List<DomainEvent> events = processor.process(domain, command);
                                    for (DomainEvent event : events) {
                                        domain.apply(event);
                                    }
                                    return sysDictItemDomainRepository.save(domain);
                                }))
                        .then());
    }

    private TransactionalOperator transactionalOperator() {
        return TransactionalOperator.create(transactionManager);
    }
}
