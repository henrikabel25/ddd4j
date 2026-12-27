package com.ddd4j.application.service.menu;

import com.ddd4j.domain.CommandProcessor;
import com.ddd4j.domain.CommandProcessorRegister;
import com.ddd4j.domain.DomainEvent;
import com.ddd4j.domain.menu.commands.SysMenuEventCommand;
import com.ddd4j.application.service.common.WriteLookupQuerySupport;
import com.ddd4j.application.service.permissionColumn.PermissionColumnRuleApplicationService;
import com.ddd4j.application.service.permissionRow.PermissionRowApplicationService;
import com.ddd4j.domain.event.ActionDomainEvent;
import com.ddd4j.domain.menu.DeleteSysMenuByIdDomainService;
import com.ddd4j.domain.menu.SysMenuDomain;
import com.ddd4j.domain.menu.SysMenuDomainRepository;
import com.ddd4j.infrastructure.cache.util.ReactiveRedisCacheHelper;
import com.ddd4j.infrastructure.persistence.entity.SysMenuTreeNodeEntity;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Component
@RequiredArgsConstructor
public class DeleteSysMenuByIdDomainServiceImpl implements DeleteSysMenuByIdDomainService {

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
        return writeLookupQuerySupport.menuSubtreeIds(ids,
                        domain -> !Boolean.TRUE.equals(domain.getDeleteStatus()))
                .flatMap(allIds -> writeLookupQuerySupport.menusByIds(allIds)
                        .flatMapMany(Flux::fromIterable)
                        .filter(domain -> !Boolean.TRUE.equals(domain.getDeleteStatus()))
                        .concatMap(domain -> {
                            SysMenuEventCommand command = new SysMenuEventCommand();
                            command.setEventAction(ActionDomainEvent.DELETED);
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
                        .then(permissionRowApplicationService.cascadeDeleteByMenuIds(allIds))
                        .then(permissionColumnRuleApplicationService.cascadeWipeByMenuIds(allIds))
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

    static List<Long> collectDescendantIds(Collection<SysMenuTreeNodeEntity> allMenus, Collection<Long> rootIds) {
        Map<Long, List<SysMenuTreeNodeEntity>> parentIndex = allMenus.stream()
                .filter(e -> e.getParentId() != null)
                .collect(Collectors.groupingBy(SysMenuTreeNodeEntity::getParentId));
        java.util.Set<Long> result = new java.util.LinkedHashSet<>(rootIds);
        ArrayDeque<Long> queue = new ArrayDeque<>(rootIds);
        while (!queue.isEmpty()) {
            Long parentId = queue.poll();
            List<SysMenuTreeNodeEntity> children = parentIndex.get(parentId);
            if (children == null) {
                continue;
            }
            for (SysMenuTreeNodeEntity child : children) {
                if (result.add(child.getId())) {
                    queue.offer(child.getId());
                }
            }
        }
        return result.stream().toList();
    }

    private static List<List<Long>> partition(List<Long> list, int size) {
        List<List<Long>> partitions = new ArrayList<>();
        for (int i = 0; i < list.size(); i += size) {
            partitions.add(list.subList(i, Math.min(i + size, list.size())));
        }
        return partitions;
    }
}
