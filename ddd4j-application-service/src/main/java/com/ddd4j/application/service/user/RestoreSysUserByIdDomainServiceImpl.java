package com.ddd4j.application.service.user;

import com.ddd4j.domain.CommandProcessor;
import com.ddd4j.domain.CommandProcessorRegister;
import com.ddd4j.domain.DomainEvent;
import com.ddd4j.domain.user.SysUserDomain;
import com.ddd4j.domain.user.commands.SysUserEventCommand;
import com.ddd4j.domain.auth.ReactiveSecurityUtils;
import com.ddd4j.domain.event.ActionDomainEvent;
import com.ddd4j.domain.user.RestoreSysUserByIdDomainService;
import com.ddd4j.domain.user.SysUserDomainRepository;
import com.ddd4j.domain.user.UserId;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import java.util.List;

@Component
@RequiredArgsConstructor
public class RestoreSysUserByIdDomainServiceImpl implements RestoreSysUserByIdDomainService {

    private final SysUserDomainRepository sysUserDomainRepository;

    @Override
    public Mono<Void> restoreByIds(List<Long> ids) {
        return Flux.fromIterable(ids)
                .flatMap(id -> sysUserDomainRepository.load(new UserId(id))
                        .flatMap(domain -> {
                            SysUserEventCommand command = new SysUserEventCommand();
                            command.setEventAction(ActionDomainEvent.RESTORED);
                            command.setEntityId(id);
                            command.setId(id);
                            CommandProcessor<SysUserDomain, SysUserEventCommand> processor =
                                    CommandProcessorRegister.mappingCommandProcessor(command);
                            List<DomainEvent> events = processor.process(domain, command);
                            for (DomainEvent event : events) {
                                domain.apply(event);
                            }
                            return sysUserDomainRepository.save(domain);
                        }), ReactiveSecurityUtils.concurrency())
                .then();
    }
}
