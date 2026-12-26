package com.ddd4j.application.service.permissionRow;

import com.ddd4j.domain.CommandProcessor;
import com.ddd4j.domain.CommandProcessorRegister;
import com.ddd4j.domain.DomainEvent;
import com.ddd4j.domain.permissionRow.PermissionRowDomain;
import com.ddd4j.domain.permissionRow.commands.PermissionRowEventCommand;
import com.ddd4j.domain.auth.ReactiveSecurityUtils;
import com.ddd4j.domain.event.ActionDomainEvent;
import com.ddd4j.domain.permissionRow.PermissionRowDomainRepository;
import com.ddd4j.domain.permissionRow.PermissionRowId;
import com.ddd4j.domain.permissionRow.exception.PermissionRowNotFoundException;
import com.ddd4j.domain.permissionRow.WipePermissionRowDomainService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import java.util.List;

@Component
@RequiredArgsConstructor
public class WipePermissionRowDomainServiceImpl implements WipePermissionRowDomainService {

    private final PermissionRowDomainRepository domainRepository;

    @Override
    public Mono<Void> wipeByIds(List<Long> ids) {
        return Flux.fromIterable(ids)
                .concatMap(id -> domainRepository.load(new PermissionRowId(id))
                        .switchIfEmpty(Mono.error(new PermissionRowNotFoundException()))
                        .filter(domain -> domain.getPermissionRowBasicInfo() != null)
                        .switchIfEmpty(Mono.error(new PermissionRowNotFoundException()))
                        .flatMap(domain -> {
                            PermissionRowEventCommand command = new PermissionRowEventCommand();
                            command.setEventAction(ActionDomainEvent.WIPED);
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
