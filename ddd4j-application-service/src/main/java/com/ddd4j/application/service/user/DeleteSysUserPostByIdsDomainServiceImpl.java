package com.ddd4j.application.service.user;

import com.ddd4j.domain.CommandProcessor;
import com.ddd4j.domain.CommandProcessorRegister;
import com.ddd4j.domain.DomainEvent;
import com.ddd4j.domain.user.SysUserPostDomain;
import com.ddd4j.domain.user.commands.SysUserPostEventCommand;
import com.ddd4j.domain.auth.ReactiveSecurityUtils;
import com.ddd4j.domain.event.ActionDomainEvent;
import com.ddd4j.domain.user.DeleteSysUserPostByIdsDomainService;
import com.ddd4j.domain.user.UserPostId;
import com.ddd4j.domain.user.SysUserPostDomainRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import java.util.List;

@Component
@RequiredArgsConstructor
public class DeleteSysUserPostByIdsDomainServiceImpl implements DeleteSysUserPostByIdsDomainService {

    private final SysUserPostDomainRepository sysUserPostDomainRepository;

    @Override
    public Mono<Void> deleteByIds(List<Long> ids) {
        return Flux.fromIterable(ids)
                .flatMap(id -> sysUserPostDomainRepository.load(new UserPostId(id))
                        .flatMap(domain -> {
                            SysUserPostEventCommand command = new SysUserPostEventCommand();
                            command.setEventAction(ActionDomainEvent.DELETED);
                            command.setEntityId(id);
                            command.setId(id);
                            CommandProcessor<SysUserPostDomain, SysUserPostEventCommand> processor =
                                    CommandProcessorRegister.mappingCommandProcessor(command);
                            List<DomainEvent> events = processor.process(domain, command);
                            for (DomainEvent event : events) {
                                domain.apply(event);
                            }
                            return sysUserPostDomainRepository.save(domain);
                        }), ReactiveSecurityUtils.concurrency()).then();
    }
}
