package com.ddd4j.application.service.permissionRow;

import com.ddd4j.domain.CommandProcessor;
import com.ddd4j.domain.CommandProcessorRegister;
import com.ddd4j.domain.DomainEvent;
import com.ddd4j.domain.permissionRow.commands.PermissionRowEventCommand;
import com.ddd4j.domain.auth.ReactiveSecurityUtils;
import com.ddd4j.domain.event.ActionDomainEvent;
import com.ddd4j.domain.permissionRow.*;
import com.ddd4j.domain.permissionRow.exception.PermissionRowNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import java.util.List;

@Component
@RequiredArgsConstructor
public class RestorePermissionRowDomainServiceImpl implements RestorePermissionRowDomainService {

    private final PermissionRowDomainRepository domainRepository;

    @Override
    public Mono<Void> restoreByIds(List<Long> ids) {
        return Flux.fromIterable(ids)
                .concatMap(id -> domainRepository.load(new PermissionRowId(id))
                        .switchIfEmpty(Mono.error(new PermissionRowNotFoundException()))
                        .filter(domain -> Boolean.TRUE.equals(domain.getDeleteStatus()))
                        .switchIfEmpty(Mono.error(new PermissionRowNotFoundException()))
                        .flatMap(domain -> {
                            PermissionRowEventCommand command = new PermissionRowEventCommand();
                            command.setEventAction(ActionDomainEvent.RESTORED);
                            command.setEntityId(id);
                            command.setId(id);
                            CommandProcessor<PermissionRowDomain, PermissionRowEventCommand> processor =
                                    CommandProcessorRegister.mappingCommandProcessor(command);
                            List<DomainEvent> events = processor.process(domain, command);
                            for (DomainEvent event : events) {
                                domain.apply(event);
                            }
                            return domainRepository.save(domain);
                        }))
                .then();
    }
}
