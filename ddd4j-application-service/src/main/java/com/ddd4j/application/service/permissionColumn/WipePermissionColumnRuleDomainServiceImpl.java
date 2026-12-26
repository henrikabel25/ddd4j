package com.ddd4j.application.service.permissionColumn;

import com.ddd4j.domain.CommandProcessor;
import com.ddd4j.domain.CommandProcessorRegister;
import com.ddd4j.domain.DomainEvent;
import com.ddd4j.domain.permissionColumn.PermissionColumnRuleDomain;
import com.ddd4j.domain.permissionColumn.commands.PermissionColumnRuleEventCommand;
import com.ddd4j.domain.event.ActionDomainEvent;
import com.ddd4j.domain.permissionColumn.exception.PermissionColumnNotFoundException;
import com.ddd4j.domain.permissionColumn.PermissionColumnRuleDomainRepository;
import com.ddd4j.domain.permissionColumn.PermissionColumnRuleId;
import com.ddd4j.domain.permissionColumn.WipePermissionColumnRuleDomainService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import java.util.List;

@Component
@RequiredArgsConstructor
public class WipePermissionColumnRuleDomainServiceImpl implements WipePermissionColumnRuleDomainService {

    private final PermissionColumnRuleDomainRepository domainRepository;

    @Override
    public Mono<Void> wipeByIds(List<Long> ids) {
        return Flux.fromIterable(ids)
                .concatMap(id -> domainRepository.load(new PermissionColumnRuleId(id))
                        .switchIfEmpty(Mono.error(new PermissionColumnNotFoundException()))
                        .filter(domain -> domain.getPermissionColumnRuleBasicInfo() != null)
                        .switchIfEmpty(Mono.error(new PermissionColumnNotFoundException()))
                        .flatMap(domain -> {
                            PermissionColumnRuleEventCommand command = new PermissionColumnRuleEventCommand();
                            command.setEventAction(ActionDomainEvent.WIPED);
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
