package com.ddd4j.application.service.permissionColumn;

import com.ddd4j.domain.CommandProcessor;
import com.ddd4j.domain.CommandProcessorRegister;
import com.ddd4j.domain.DomainEvent;
import com.ddd4j.domain.permissionColumn.commands.PermissionColumnRuleEventCommand;
import com.ddd4j.domain.event.ActionDomainEvent;
import com.ddd4j.domain.permissionColumn.exception.PermissionColumnNotFoundException;
import com.ddd4j.domain.permissionColumn.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import java.util.List;

@Component
@RequiredArgsConstructor
public class DeletePermissionColumnRuleDomainServiceImpl implements DeletePermissionColumnRuleDomainService {

    private final PermissionColumnRuleDomainRepository domainRepository;

    @Override
    public Mono<Void> deleteByIds(List<Long> ids) {
        return Flux.fromIterable(ids)
                .concatMap(id -> domainRepository.load(new PermissionColumnRuleId(id))
                        .switchIfEmpty(Mono.error(new PermissionColumnNotFoundException()))
                        .filter(domain -> !Boolean.TRUE.equals(domain.getDeleteStatus()))
                        .switchIfEmpty(Mono.error(new PermissionColumnNotFoundException()))
                        .flatMap(domain -> {
                            PermissionColumnRuleEventCommand command = new PermissionColumnRuleEventCommand();
                            command.setEventAction(ActionDomainEvent.DELETED);
                            command.setEntityId(id);
                            command.setId(id);
                            CommandProcessor<PermissionColumnRuleDomain, PermissionColumnRuleEventCommand> processor =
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
