package com.ddd4j.application.service.menu;

import com.ddd4j.domain.CommandProcessor;
import com.ddd4j.domain.CommandProcessorRegister;
import com.ddd4j.domain.DomainEvent;
import com.ddd4j.domain.menu.commands.SysMenuEventCommand;
import com.ddd4j.application.service.common.WriteLookupQuerySupport;
import com.ddd4j.application.service.menu.dto.SysMenuCommand;
import com.ddd4j.application.service.permissionColumn.ColumnScopeWriteGuard;
import com.ddd4j.application.service.request.RequestIdApplicationService;
import com.ddd4j.domain.event.ActionDomainEvent;
import com.ddd4j.domain.menu.*;
import com.ddd4j.domain.util.IdTemp;
import com.ddd4j.infrastructure.cache.util.ReactiveRedisCacheHelper;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import java.util.*;

@Service
@RequiredArgsConstructor
public class SysMenuApplicationService {

    private static final String CREATE_API = "/sys/menu/create";

    private final SysMenuDomainRepository sysMenuDomainRepository;

    private final WipeSysMenuByIdsDomainService wipeSysMenuByIdsDomainService;

    private final DeleteSysMenuByIdDomainService deleteSysMenuByIdDomainService;

    private final RestoreSysMenuByIdDomainService restoreSysMenuByIdDomainService;

    private final ReactiveRedisCacheHelper reactiveRedisCacheHelper;

    private final ColumnScopeWriteGuard columnScopeWriteGuard;

    private final RequestIdApplicationService requestIdApplicationService;

    @Autowired(required = false)
    private WriteLookupQuerySupport writeLookupQuerySupport;

    public Mono<Long> create(SysMenuEventCommand command) {
        if (command == null) {
            return Mono.empty();
        }
        if (command.getRequestId() == null) {
            command.setRequestId(IdTemp.generateId());
        }
        SysMenuCommand guardCommand = toAppCommand(command);
        return columnScopeWriteGuard.guardCreate(SysMenuCommand.class, guardCommand)
                .then(Mono.defer(() -> {
                    copyFromGuard(guardCommand, command);
                    Long requestId = command.getRequestId();
                    return requestIdApplicationService.execute(requestId, CREATE_API,
                            () -> createEvent(command));
                }));
    }

    public Mono<Long> create(SysMenuCommand command) {
        SysMenuEventCommand eventCommand = toEventCommand(command);
        eventCommand.setEventAction(ActionDomainEvent.CREATED);
        return create(eventCommand);
    }

    private Mono<Long> createEvent(SysMenuEventCommand command) {
        if (command.getEventAction() == null) {
            command.setEventAction(ActionDomainEvent.CREATED);
        }
        command.setParentId(normalizeParentId(command.getParentId()));
        return computeParentInfo(command.getParentId())
                .flatMap(parentInfo -> {
                    command.setDepth(parentInfo.depth());
                    command.setParentTreePath(parentInfo.treePath());
                    SysMenuDomain domain = new SysMenuDomain();
                    domain.setDeleteStatus(false);
                    CommandProcessor<SysMenuDomain, SysMenuEventCommand> processor =
                            CommandProcessorRegister.mappingCommandProcessor(command);
                    List<DomainEvent> events = processor.process(domain, command);
                    for (DomainEvent event : events) {
                        domain.apply(event);
                    }
                    return sysMenuDomainRepository.save(domain);
                })
                .doFinally(signalType -> invalidateMenuCaches().subscribe());
    }

    public Mono<Void> update(SysMenuCommand command) {
        return columnScopeWriteGuard.requireUpdateKey(SysMenuCommand.class, command)
                .then(Mono.defer(() -> sysMenuDomainRepository.load(new MenuId(command.getId()))))
                .flatMap(domain -> 
                                columnScopeWriteGuard.guardUpdate(SysMenuCommand.class, command, domain)
                        .then(Mono.defer(() -> updateEvent(command, domain))))
                .then();
    }

    private Mono<Void> updateEvent(SysMenuCommand command, SysMenuDomain domain) {
        Long oldParentId = domain.getParentId() != null ? domain.getParentId().value() : null;
        Long newParentId = normalizeParentId(command.getParentId());
        command.setParentId(newParentId);
        boolean parentChanged = !Objects.equals(oldParentId, newParentId);
        return computeParentInfo(newParentId)
                .flatMap(newParentInfo -> {
                    Mono<Void> cycleCheck = parentChanged
                            ? validateNoCycle(command.getId(), newParentId) : Mono.empty();
                    return cycleCheck.then(Mono.defer(() -> {
                        Integer oldDepth = domain.getDepth();
                        String oldTreePath = domain.getTreePath();
                        Integer newDepth = parentChanged ? newParentInfo.depth() : oldDepth;
                        String newTreePath = parentChanged
                                ? buildTreePath(newParentInfo.treePath(), command.getId())
                                : oldTreePath;

                        SysMenuEventCommand eventCommand = toEventCommand(command, domain);
                        eventCommand.setEventAction(ActionDomainEvent.UPDATED);
                        eventCommand.setEntityId(command.getId());
                        eventCommand.setId(command.getId());
                        eventCommand.setDepth(newDepth);
                        eventCommand.setTreePath(newTreePath);
                        CommandProcessor<SysMenuDomain, SysMenuEventCommand> processor =
                                CommandProcessorRegister.mappingCommandProcessor(eventCommand);
                        List<DomainEvent> events = processor.process(domain, eventCommand);
                        for (DomainEvent event : events) {
                            domain.apply(event);
                        }
                        return sysMenuDomainRepository.save(domain)
                                .flatMap(savedId -> parentChanged
                                        ? updateDescendantsIfNeeded(command.getId(), oldDepth, oldTreePath,
                                        newDepth, newTreePath)
                                        : Mono.empty())
                                .doFinally(signalType -> invalidateMenuCaches().subscribe());
                    }));
                });
    }

    public Mono<Void> delete(List<Long> ids) {
        return deleteSysMenuByIdDomainService.deleteByIds(ids);
    }

    public Mono<Void> wipe(List<Long> ids) {
        return wipeSysMenuByIdsDomainService.deleteByIds(ids);
    }

    public Mono<Void> restore(List<Long> ids) {
        return restoreSysMenuByIdDomainService.restoreByIds(ids);
    }

    private Mono<ParentInfo> computeParentInfo(Long parentId) {
        if (parentId == null || parentId == 0) {
            return Mono.just(new ParentInfo(0, "/"));
        }
        return sysMenuDomainRepository.load(new MenuId(parentId))
                .map(parent -> new ParentInfo(
                        parent.getDepth() != null ? parent.getDepth() + 1 : 1,
                        parent.getTreePath()))
                .switchIfEmpty(Mono.just(new ParentInfo(0, "/")));
    }

    private String buildTreePath(String parentTreePath, Long id) {
        if (parentTreePath == null) {
            return null;
        }
        String base = parentTreePath.endsWith("/") ? parentTreePath : parentTreePath + "/";
        String candidate = base + id + "/";
        return candidate.length() <= 500 ? candidate : null;
    }

    private Mono<Void> validateNoCycle(Long currentId, Long newParentId) {
        if (newParentId == null || newParentId == 0 || currentId == null) {
            return Mono.empty();
        }
        if (writeLookupQuerySupport == null) {
            return Mono.error(new IllegalStateException("Write lookup support is unavailable"));
        }
        return validateParentWalk(currentId, newParentId, new HashSet<>());
    }

    private Mono<Void> validateParentWalk(Long currentId, Long cursor, Set<Long> visited) {
        if (cursor == null || cursor == 0 || !visited.add(cursor)) {
            return Mono.empty();
        }
        if (cursor.equals(currentId)) {
            return Mono.error(new IllegalArgumentException("Cannot move a node under its own descendant"));
        }
        return writeLookupQuerySupport.loadMenu(cursor)
                .flatMap(menu -> {
                    Long parentId = menu.getParentId() == null ? null : menu.getParentId().value();
                    return validateParentWalk(currentId, parentId, visited);
                });
    }

    private Mono<Void> updateDescendantsIfNeeded(Long menuId, Integer oldDepth, String oldTreePath,
                                                   Integer newDepth, String newTreePath) {
        if (menuId == null || oldDepth == null || newDepth == null) {
            return Mono.empty();
        }
        if (oldDepth.equals(newDepth) && Objects.equals(oldTreePath, newTreePath)) {
            return Mono.empty();
        }
        if (writeLookupQuerySupport == null) {
            return Mono.error(new IllegalStateException("Write lookup support is unavailable"));
        }
        int depthDelta = newDepth - oldDepth;
        return updateDescendantChildren(menuId, oldTreePath, newTreePath, depthDelta).then();
    }

    private Mono<Void> updateDescendantChildren(Long parentId, String ancestorOldTreePath,
                                                String ancestorNewTreePath, int depthDelta) {
        return writeLookupQuerySupport.menusByParent(parentId)
                .flatMap(children -> {
                    List<SysMenuDomain> active = new ArrayList<>(children.stream()
                            .filter(domain -> !Boolean.TRUE.equals(domain.getDeleteStatus()))
                            .filter(domain -> domain.getMenuId() != null && domain.getMenuId().value() != null)
                            .toList());
                    Collections.reverse(active);
                    return Flux.fromIterable(active)
                            .concatMap(domain -> {
                                Integer oldDepth = domain.getDepth();
                                String oldTreePath = domain.getTreePath();
                                Integer newDepth = oldDepth != null ? oldDepth + depthDelta : null;
                                String newTreePath = computeNewTreePath(oldTreePath, ancestorOldTreePath,
                                        ancestorNewTreePath);
                                SysMenuEventCommand eventCommand = toEventCommand(domain);
                                eventCommand.setEventAction(ActionDomainEvent.UPDATED);
                                eventCommand.setEntityId(domain.getMenuId().value());
                                eventCommand.setId(domain.getMenuId().value());
                                eventCommand.setDepth(newDepth);
                                eventCommand.setTreePath(newTreePath);
                                CommandProcessor<SysMenuDomain, SysMenuEventCommand> processor =
                                        CommandProcessorRegister.mappingCommandProcessor(eventCommand);
                                List<DomainEvent> events = processor.process(domain, eventCommand);
                                for (DomainEvent event : events) {
                                    domain.apply(event);
                                }
                                Long childId = domain.getMenuId().value();
                                return sysMenuDomainRepository.save(domain)
                                        .then(Mono.defer(() -> updateDescendantChildren(childId, oldTreePath,
                                                newTreePath, depthDelta)));
                            })
                            .then();
                });
    }

    private String computeNewTreePath(String oldTreePath, String ancestorOldTreePath, String ancestorNewTreePath) {
        if (oldTreePath == null) {
            return null;
        }
        if (ancestorOldTreePath == null || ancestorNewTreePath == null) {
            return oldTreePath;
        }
        if (!oldTreePath.startsWith(ancestorOldTreePath)) {
            return oldTreePath;
        }
        String suffix = oldTreePath.substring(ancestorOldTreePath.length());
        String prefix = ancestorNewTreePath.endsWith("/") ? ancestorNewTreePath : ancestorNewTreePath + "/";
        String candidate = prefix + suffix;
        return candidate.length() <= 500 ? candidate : null;
    }

    private Mono<Void> invalidateMenuCaches() {
        return reactiveRedisCacheHelper.deleteCache("user:*:menuWithPermissions").onErrorResume(e -> Mono.empty())
                .then(reactiveRedisCacheHelper.deleteCache("user:*:menuWithoutPermissions").onErrorResume(e -> Mono.empty()))
                .then(reactiveRedisCacheHelper.deleteCache("auth:user:detail:*").onErrorResume(e -> Mono.empty()));
    }

    private SysMenuCommand toAppCommand(SysMenuEventCommand command) {
        SysMenuCommand app = new SysMenuCommand();
        app.setId(command.getId());
        app.setParentId(command.getParentId());
        app.setName(command.getName());
        app.setPath(command.getPath());
        app.setComponent(command.getComponent());
        app.setRedirect(command.getRedirect());
        app.setApi(command.getApi());
        app.setPermission(command.getPermission());
        app.setOrder(command.getOrder());
        app.setTitle(command.getTitle());
        app.setAffixTab(command.getAffixTab());
        app.setNoBasicLayout(command.getNoBasicLayout());
        app.setIcon(command.getIcon());
        app.setMenuType(command.getMenuType());
        app.setVisible(command.getVisible());
        app.setEmbedded(command.getEmbedded());
        app.setMenuStatus(command.getMenuStatus());
        app.setDeptId(command.getDeptId());
        return app;
    }

    private void copyFromGuard(SysMenuCommand guard, SysMenuEventCommand command) {
        command.setId(guard.getId());
        command.setParentId(guard.getParentId());
        command.setName(guard.getName());
        command.setPath(guard.getPath());
        command.setComponent(guard.getComponent());
        command.setRedirect(guard.getRedirect());
        command.setApi(guard.getApi());
        command.setPermission(guard.getPermission());
        command.setOrder(guard.getOrder());
        command.setTitle(guard.getTitle());
        command.setAffixTab(guard.getAffixTab());
        command.setNoBasicLayout(guard.getNoBasicLayout());
        command.setIcon(guard.getIcon());
        command.setMenuType(guard.getMenuType());
        command.setVisible(guard.getVisible());
        command.setEmbedded(guard.getEmbedded());
        command.setMenuStatus(guard.getMenuStatus());
        command.setDeptId(guard.getDeptId());
    }

    private SysMenuEventCommand toEventCommand(SysMenuCommand command) {
        SysMenuEventCommand event = new SysMenuEventCommand();
        event.setId(command.getId());
        event.setParentId(command.getParentId());
        event.setName(command.getName());
        event.setPath(command.getPath());
        event.setComponent(command.getComponent());
        event.setRedirect(command.getRedirect());
        event.setApi(command.getApi());
        event.setPermission(command.getPermission());
        event.setOrder(command.getOrder());
        event.setTitle(command.getTitle());
        event.setAffixTab(command.getAffixTab());
        event.setNoBasicLayout(command.getNoBasicLayout());
        event.setIcon(command.getIcon());
        event.setMenuType(command.getMenuType());
        event.setVisible(command.getVisible());
        event.setEmbedded(command.getEmbedded());
        event.setMenuStatus(command.getMenuStatus());
        event.setDeptId(command.getDeptId());
        return event;
    }

    private SysMenuEventCommand toEventCommand(SysMenuCommand command, SysMenuDomain domain) {
        return toEventCommand(command);
    }

    private Long normalizeParentId(Long parentId) {
        return parentId == null || parentId == 0L ? null : parentId;
    }

    private SysMenuEventCommand toEventCommand(SysMenuDomain domain) {
        SysMenuEventCommand event = new SysMenuEventCommand();
        event.setEntityId(domain.getMenuId().value());
        event.setId(domain.getMenuId().value());
        event.setParentId(domain.getParentId() == null ? null : domain.getParentId().value());
        event.setName(domain.getName());
        event.setRedirect(domain.getCatalog() == null ? null : domain.getCatalog().menuRedirect());
        event.setPath(domain.getMenu() == null ? null : domain.getMenu().menuPath());
        event.setComponent(domain.getMenu() == null ? null : domain.getMenu().component());
        event.setAffixTab(domain.getMenu() == null ? null : domain.getMenu().affixTab());
        event.setNoBasicLayout(domain.getMenu() == null ? null : domain.getMenu().noBasicLayout());
        event.setEmbedded(domain.getMenu() == null ? null : domain.getMenu().embedded());
        event.setPermission(domain.getButton() == null ? null : domain.getButton().permission());
        event.setApi(domain.getButton() == null ? null : domain.getButton().api());
        event.setOrder(domain.getMenuExtendInfo() == null ? null : domain.getMenuExtendInfo().order());
        event.setTitle(domain.getMenuExtendInfo() == null ? null : domain.getMenuExtendInfo().title());
        event.setIcon(domain.getMenuExtendInfo() == null ? null : domain.getMenuExtendInfo().icon());
        event.setMenuType(domain.getMenuExtendInfo() == null ? null : domain.getMenuExtendInfo().menuType());
        event.setVisible(domain.getMenuExtendInfo() == null ? null : domain.getMenuExtendInfo().visible());
        event.setMenuStatus(domain.getMenuExtendInfo() == null ? null : domain.getMenuExtendInfo().menuStatus());
        event.setDeptId(domain.getDeptId());
        event.setDepth(domain.getDepth());
        event.setTreePath(domain.getTreePath());
        return event;
    }

    private record ParentInfo(Integer depth, String treePath) {
    }
}
