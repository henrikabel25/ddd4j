package com.ddd4j.application.service.dict;

import com.ddd4j.application.service.dict.dto.SysDictCommand;
import com.ddd4j.application.service.permissionColumn.ColumnScopeWriteGuard;
import com.ddd4j.application.service.request.RequestIdApplicationService;
import com.ddd4j.domain.CommandProcessor;
import com.ddd4j.domain.CommandProcessorRegister;
import com.ddd4j.domain.DomainEvent;
import com.ddd4j.domain.dict.DeleteSysDictByIdDomainService;
import com.ddd4j.domain.dict.DictId;
import com.ddd4j.domain.dict.RestoreSysDictByIdDomainService;
import com.ddd4j.domain.dict.SysDictDomain;
import com.ddd4j.domain.dict.SysDictDomainFactory;
import com.ddd4j.domain.dict.SysDictDomainRepository;
import com.ddd4j.domain.dict.WipeSysDictByIdsDomainService;
import com.ddd4j.domain.dict.commands.SysDictCreateCommand;
import com.ddd4j.domain.dict.commands.SysDictUpdateCommand;
import com.ddd4j.domain.event.EventPublisher;
import com.ddd4j.domain.event.EventTable;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.ReactiveTransactionManager;
import org.springframework.transaction.reactive.TransactionalOperator;
import reactor.core.publisher.Mono;
import java.util.List;

@Service
@RequiredArgsConstructor
public class SysDictApplicationService {

    private static final String CREATE_API = "/sys/dict/create";

    private final SysDictDomainRepository sysDictDomainRepository;

    private final SysDictDomainFactory sysDictDomainFactory;

    private final EventPublisher eventPublisher;

    private final RequestIdApplicationService requestIdApplicationService;

    private final WipeSysDictByIdsDomainService wipeSysDictByIdsDomainService;

    private final DeleteSysDictByIdDomainService deleteSysDictByIdDomainService;

    private final RestoreSysDictByIdDomainService restoreSysDictByIdDomainService;

    private final ColumnScopeWriteGuard columnScopeWriteGuard;

    private final ReactiveTransactionManager transactionManager;

    public Mono<Long> create(SysDictCreateCommand command) {
        SysDictCommand guardCommand = new SysDictCommand();
        guardCommand.setDictName(command.getDictName());
        guardCommand.setDictCode(command.getDictCode());
        guardCommand.setSortOrder(command.getSortOrder());
        guardCommand.setDictStatus(command.getDictStatus());
        return columnScopeWriteGuard.guardCreate(SysDictCommand.class, guardCommand)
                .then(Mono.defer(() -> {
                    command.setDictName(guardCommand.getDictName());
                    command.setDictCode(guardCommand.getDictCode());
                    command.setSortOrder(guardCommand.getSortOrder());
                    command.setDictStatus(guardCommand.getDictStatus());
                    Long requestId = command.getRequestId();
                    return requestIdApplicationService.execute(requestId, CREATE_API,
                            () -> createDict(command));
                }));
    }

    private Mono<Long> createDict(SysDictCreateCommand command) {
        return transactionalOperator().transactional(Mono.defer(() -> {
            SysDictDomain dictDomain = sysDictDomainFactory.newInstance();
            SysDictCreateCommand createCommand = new SysDictCreateCommand();
            createCommand.setRequestId(command.getRequestId());
            createCommand.setDictName(command.getDictName());
            createCommand.setDictCode(command.getDictCode());
            createCommand.setSortOrder(command.getSortOrder());
            createCommand.setDictStatus(command.getDictStatus());

            CommandProcessor<SysDictDomain, SysDictCreateCommand> processor =
                    CommandProcessorRegister.mappingCommandProcessor(createCommand);
            List<DomainEvent> events = processor.process(dictDomain, createCommand);
            for (DomainEvent event : events) {
                dictDomain.apply(event);
            }
            Long dictId = dictDomain.getDictId().value();
            return sysDictDomainRepository.save(dictDomain).thenReturn(dictId);
        }));
    }

    public Mono<Void> update(SysDictCommand command) {
        if (command == null) {
            return Mono.empty();
        }
        return columnScopeWriteGuard.requireUpdateKey(SysDictCommand.class, command)
                        .then(sysDictDomainRepository.load(new DictId(command.getId())))
                .flatMap(oldDomain -> columnScopeWriteGuard.guardUpdate(SysDictCommand.class, command, oldDomain)
                        .then(Mono.defer(() -> updateDict(command))))
                .then();
    }

    private Mono<Void> updateDict(SysDictCommand command) {
        return transactionalOperator().transactional(
                sysDictDomainRepository.load(new DictId(command.getId()))
                        .flatMap(domain -> {
                            SysDictUpdateCommand updateCommand = new SysDictUpdateCommand();
                            updateCommand.setEntityId(domain.getDictId().value());
                            updateCommand.setDictName(command.getDictName());
                            updateCommand.setDictCode(command.getDictCode());
                            updateCommand.setSortOrder(command.getSortOrder());
                            updateCommand.setDictStatus(command.getDictStatus());

                            CommandProcessor<SysDictDomain, SysDictUpdateCommand> processor =
                                    CommandProcessorRegister.mappingCommandProcessor(updateCommand);
                            List<DomainEvent> events = processor.process(domain, updateCommand);
                            for (DomainEvent event : events) {
                                domain.apply(event);
                            }
                            return sysDictDomainRepository.save(domain).then();
                        }));
    }

    public Mono<Void> delete(List<Long> ids) {
        return deleteSysDictByIdDomainService.deleteByIds(ids);
    }

    public Mono<Void> wipe(List<Long> ids) {
        return wipeSysDictByIdsDomainService.deleteByIds(ids);
    }

    public Mono<Void> restore(List<Long> ids) {
        return restoreSysDictByIdDomainService.restoreByIds(ids);
    }

    private TransactionalOperator transactionalOperator() {
        return TransactionalOperator.create(transactionManager);
    }
}
