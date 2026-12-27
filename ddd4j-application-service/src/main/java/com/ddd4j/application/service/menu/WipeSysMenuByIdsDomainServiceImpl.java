package com.ddd4j.application.service.menu;

import com.ddd4j.domain.CommandProcessor;
import com.ddd4j.domain.CommandProcessorRegister;
import com.ddd4j.domain.DomainEvent;
import com.ddd4j.domain.menu.commands.SysMenuEventCommand;
import com.ddd4j.application.service.common.WriteLookupQuerySupport;
import com.ddd4j.application.service.permissionColumn.PermissionColumnRuleApplicationService;
import com.ddd4j.application.service.permissionRow.PermissionRowApplicationService;
import com.ddd4j.domain.event.ActionDomainEvent;
import com.ddd4j.domain.menu.SysMenuDomain;
import com.ddd4j.domain.menu.SysMenuDomainRepository;
import com.ddd4j.domain.menu.WipeSysMenuByIdsDomainService;
import com.ddd4j.infrastructure.cache.util.ReactiveRedisCacheHelper;
import com.ddd4j.infrastructure.persistence.entity.SysMenuTreeNodeEntity;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import java.util.List;

@Component
@RequiredArgsConstructor
public class WipeSysMenuByIdsDomainServiceImpl implements WipeSysMenuByIdsDomainService {

    private final SysMenuDomainRepository sysMenuDomainRepository;

    private final ReactiveRedisCacheHelper reactiveRedisCacheHelper;

    private final PermissionRowApplicationService permissionRowApplicationService;

    private final PermissionColumnRuleApplicationService permissionColumnRuleApplicationService;

    @Autowired(required = false)
    private WriteLookupQuerySupport writeLookupQuerySupport;

    @Override
    public Mono<Void> deleteByIds(List<Long> ids) {
        if (CollectionUtils.isEmpty(ids)) {
            return Mono.empty();
        }
        if (writeLookupQuerySupport == null) {
            return Mono.error(new IllegalStateException("Write lookup support is unavailable"));
        }
        return writeLookupQuerySupport.menuSubtreeIds(ids, domain -> true)
                .flatMap(allIds -> permissionRowApplicationService.cascadeWipeByMenuIds(allIds)
                        .then(permissionColumnRuleApplicationService.cascadeWipeByMenuIds(allIds))
                        .then(writeLookupQuerySupport.menusByIds(allIds)
                                .flatMapMany(Flux::fromIterable)
                                .filter(domain -> allIds.contains(domain.getMenuId().value()))
                                .concatMap(domain -> {
                                    SysMenuEventCommand command = new SysMenuEventCommand();
                                    command.setEventAction(ActionDomainEvent.WIPED);
                                    command.setEntityId(domain.getMenuId().value());
                                    command.setId(domain.getMenuId().value());
                                    CommandProcessor<SysMenuDomain, SysMenuEventCommand> processor =
                                            CommandProcessorRegister.mappingCommandProcessor(command);
                                    List<DomainEvent> events = processor.process(domain, command);
                                    for (DomainEvent event : events) {
                                        domain.apply(event);
                                    }
                                    return sysMenuDomainRepository.save(domain);
                                })
                                .then())
                        .then(invalidateMenuCaches()));
    }

    private SysMenuTreeNodeEntity toNode(SysMenuDomain domain) {
        SysMenuTreeNodeEntity entity = new SysMenuTreeNodeEntity();
        entity.setId(domain.getMenuId().value());
        entity.setParentId(domain.getParentId() == null ? null : domain.getParentId().value());
        entity.setDeleteStatus(domain.getDeleteStatus());
        return entity;
    }

    private Mono<Void> invalidateMenuCaches() {
        return reactiveRedisCacheHelper.deleteCache("user:*:menuWithPermissions").onErrorResume(e -> Mono.empty())
                .then(reactiveRedisCacheHelper.deleteCache("user:*:menuWithoutPermissions").onErrorResume(e -> Mono.empty()))
                .then(reactiveRedisCacheHelper.deleteCache("auth:user:detail:*").onErrorResume(e -> Mono.empty()));
    }
}
