package com.ddd4j.application.service.dict;

import com.ddd4j.application.service.dict.dto.SysDictItemCommand;
import com.ddd4j.application.service.permissionColumn.ColumnScopeWriteGuard;
import com.ddd4j.application.service.request.RequestIdApplicationService;
import com.ddd4j.domain.CommandProcessor;
import com.ddd4j.domain.CommandProcessorRegister;
import com.ddd4j.domain.DomainEvent;
import com.ddd4j.domain.dict.DeleteSysDictItemByIdDomainService;
import com.ddd4j.domain.dict.DictItemId;
import com.ddd4j.domain.dict.RestoreSysDictItemByIdDomainService;
import com.ddd4j.domain.dict.SysDictItemDomain;
import com.ddd4j.domain.dict.SysDictItemDomainFactory;
import com.ddd4j.domain.dict.SysDictItemDomainRepository;
import com.ddd4j.domain.dict.WipeSysDictItemByIdsDomainService;
import com.ddd4j.domain.dict.commands.SysDictItemCreateCommand;
import com.ddd4j.domain.dict.commands.SysDictItemUpdateCommand;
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
public class SysDictItemApplicationService {

    private static final String CREATE_API = "/sys/dict/item/create";

    private final SysDictItemDomainRepository sysDictItemDomainRepository;

    private final SysDictItemDomainFactory sysDictItemDomainFactory;

    private final EventPublisher eventPublisher;

    private final RequestIdApplicationService requestIdApplicationService;

    private final WipeSysDictItemByIdsDomainService wipeSysDictItemByIdsDomainService;

    private final DeleteSysDictItemByIdDomainService deleteSysDictItemByIdDomainService;

    private final RestoreSysDictItemByIdDomainService restoreSysDictItemByIdDomainService;

    private final ColumnScopeWriteGuard columnScopeWriteGuard;

    private final ReactiveTransactionManager transactionManager;

    public Mono<Long> create(SysDictItemCreateCommand command) {
        SysDictItemCommand guardCommand = new SysDictItemCommand();
        guardCommand.setDictId(command.getDictId());
        guardCommand.setItemLabel(command.getItemLabel());
        guardCommand.setItemValue(command.getItemValue());
        guardCommand.setSortOrder(command.getSortOrder());
        guardCommand.setItemStatus(command.getItemStatus());
        return columnScopeWriteGuard.guardCreate(SysDictItemCommand.class, guardCommand)
                .then(Mono.defer(() -> {
                    command.setDictId(guardCommand.getDictId());
                    command.setItemLabel(guardCommand.getItemLabel());
                    command.setItemValue(guardCommand.getItemValue());
                    command.setSortOrder(guardCommand.getSortOrder());
                    command.setItemStatus(guardCommand.getItemStatus());
                    Long requestId = command.getRequestId();
                    return requestIdApplicationService.execute(requestId, CREATE_API,
                            () -> createItem(command));
                }));
    }

    private Mono<Long> createItem(SysDictItemCreateCommand command) {
        return transactionalOperator().transactional(Mono.defer(() -> {
            SysDictItemDomain itemDomain = sysDictItemDomainFactory.newInstance();
            SysDictItemCreateCommand createCommand = new SysDictItemCreateCommand();
            createCommand.setRequestId(command.getRequestId());
            createCommand.setDictId(command.getDictId());
            createCommand.setItemLabel(command.getItemLabel());
            createCommand.setItemValue(command.getItemValue());
            createCommand.setSortOrder(command.getSortOrder());
            createCommand.setItemStatus(command.getItemStatus());

            CommandProcessor<SysDictItemDomain, SysDictItemCreateCommand> processor =
                    CommandProcessorRegister.mappingCommandProcessor(createCommand);
            List<DomainEvent> events = processor.process(itemDomain, createCommand);
            for (DomainEvent event : events) {
                itemDomain.apply(event);
            }
            Long itemId = itemDomain.getItemId().value();
            return sysDictItemDomainRepository.save(itemDomain).thenReturn(itemId);
        }));
    }

    public Mono<Void> update(SysDictItemCommand command) {
        if (command == null) {
            return Mono.empty();
        }
        return columnScopeWriteGuard.requireUpdateKey(SysDictItemCommand.class, command)
                        .then(sysDictItemDomainRepository.load(new DictItemId(command.getId())))
                .flatMap(oldDomain -> columnScopeWriteGuard.guardUpdate(SysDictItemCommand.class, command, oldDomain)
                        .then(Mono.defer(() -> updateItem(command))))
                .then();
    }

    private Mono<Void> updateItem(SysDictItemCommand command) {
        return transactionalOperator().transactional(
                sysDictItemDomainRepository.load(new DictItemId(command.getId()))
                        .flatMap(domain -> {
                            SysDictItemUpdateCommand updateCommand = new SysDictItemUpdateCommand();
                            updateCommand.setEntityId(domain.getItemId().value());
                            updateCommand.setItemLabel(command.getItemLabel());
                            updateCommand.setItemValue(command.getItemValue());
                            updateCommand.setSortOrder(command.getSortOrder());
                            updateCommand.setItemStatus(command.getItemStatus());

                            CommandProcessor<SysDictItemDomain, SysDictItemUpdateCommand> processor =
                                    CommandProcessorRegister.mappingCommandProcessor(updateCommand);
                            List<DomainEvent> events = processor.process(domain, updateCommand);
                            for (DomainEvent event : events) {
                                domain.apply(event);
                            }
                            return sysDictItemDomainRepository.save(domain).then();
                        }));
    }

    public Mono<Void> delete(List<Long> ids) {
        return deleteSysDictItemByIdDomainService.deleteByIds(ids);
    }

    public Mono<Void> wipe(List<Long> ids) {
        return wipeSysDictItemByIdsDomainService.deleteByIds(ids);
    }

    public Mono<Void> restore(List<Long> ids) {
        return restoreSysDictItemByIdDomainService.restoreByIds(ids);
    }

    private TransactionalOperator transactionalOperator() {
        return TransactionalOperator.create(transactionManager);
    }
}
