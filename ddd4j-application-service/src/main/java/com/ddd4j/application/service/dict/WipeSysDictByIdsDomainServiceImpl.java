package com.ddd4j.application.service.dict;

import com.ddd4j.application.service.common.WriteLookupQuerySupport;
import com.ddd4j.domain.CommandProcessor;
import com.ddd4j.domain.CommandProcessorRegister;
import com.ddd4j.domain.DomainEvent;
import com.ddd4j.domain.dict.DictId;
import com.ddd4j.domain.dict.DictItemId;
import com.ddd4j.domain.dict.SysDictDomain;
import com.ddd4j.domain.dict.SysDictDomainRepository;
import com.ddd4j.domain.dict.SysDictItemDomain;
import com.ddd4j.domain.dict.SysDictItemDomainRepository;
import com.ddd4j.domain.dict.WipeSysDictByIdsDomainService;
import com.ddd4j.domain.dict.commands.SysDictItemWipeCommand;
import com.ddd4j.domain.dict.commands.SysDictWipeCommand;
import com.ddd4j.domain.event.EventPublisher;
import com.ddd4j.domain.event.EventTable;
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
public class WipeSysDictByIdsDomainServiceImpl implements WipeSysDictByIdsDomainService {

    private final SysDictDomainRepository sysDictDomainRepository;

    private final SysDictItemDomainRepository sysDictItemDomainRepository;

    private final EventPublisher eventPublisher;

    private final ReactiveTransactionManager transactionManager;

    @Autowired(required = false)
    private WriteLookupQuerySupport writeLookupQuerySupport;

    @Override
    public Mono<Void> deleteByIds(List<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return Mono.empty();
        }
        List<Long> distinctIds = ids.stream().filter(Objects::nonNull).distinct().toList();
        if (distinctIds.isEmpty()) {
            return Mono.empty();
        }
        return transactionalOperator().transactional(
                writeLookupQuerySupport.dictItemsByDicts(distinctIds)
                        .flatMapMany(Flux::fromIterable)
                        .filter(item -> item.getDictId() != null
                                && distinctIds.contains(item.getDictId().value()))
                        .map(item -> item.getItemId().value())
                        .distinct()
                        .concatMap(this::wipeItem)
                        .thenMany(Flux.fromIterable(distinctIds)
                                .concatMap(this::wipeDict))
                        .then());
    }

    private Mono<Void> wipeItem(Long itemId) {
        return sysDictItemDomainRepository.load(new DictItemId(itemId))
                .flatMap(domain -> {
                    SysDictItemWipeCommand command = new SysDictItemWipeCommand();
                    command.setEntityId(itemId);
                    CommandProcessor<SysDictItemDomain, SysDictItemWipeCommand> processor =
                            CommandProcessorRegister.mappingCommandProcessor(command);
                    List<DomainEvent> events = processor.process(domain, command);
                    for (DomainEvent event : events) {
                        domain.apply(event);
                    }
                    return sysDictItemDomainRepository.save(domain).then();
                });
    }

    private Mono<Void> wipeDict(Long dictId) {
        return sysDictDomainRepository.load(new DictId(dictId))
                .flatMap(domain -> {
                    SysDictWipeCommand command = new SysDictWipeCommand();
                    command.setEntityId(dictId);
                    CommandProcessor<SysDictDomain, SysDictWipeCommand> processor =
                            CommandProcessorRegister.mappingCommandProcessor(command);
                    List<DomainEvent> events = processor.process(domain, command);
                    for (DomainEvent event : events) {
                        domain.apply(event);
                    }
                    return sysDictDomainRepository.save(domain).then();
                });
    }

    private TransactionalOperator transactionalOperator() {
        return TransactionalOperator.create(transactionManager);
    }
}
