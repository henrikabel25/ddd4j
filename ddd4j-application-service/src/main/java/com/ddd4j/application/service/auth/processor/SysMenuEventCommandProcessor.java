package com.ddd4j.application.service.auth.processor;

import com.ddd4j.domain.CommandProcessor;
import com.ddd4j.domain.CommandProcessorRegister;
import com.ddd4j.domain.DomainEvent;
import com.ddd4j.domain.event.ActionDomainEvent;
import com.ddd4j.domain.menu.Button;
import com.ddd4j.domain.menu.Catalog;
import com.ddd4j.domain.menu.Menu;
import com.ddd4j.domain.menu.SysMenuDomain;
import com.ddd4j.domain.menu.commands.SysMenuEventCommand;
import com.ddd4j.domain.menu.event.SysMenuEvent;
import com.ddd4j.domain.menu.exception.MenuTypeNullException;
import com.ddd4j.domain.util.IdTemp;
import lombok.NonNull;
import org.springframework.beans.BeansException;
import org.springframework.context.ApplicationContext;
import org.springframework.context.ApplicationContextAware;
import org.springframework.stereotype.Component;
import java.time.LocalDateTime;
import java.util.List;

@Component
public class SysMenuEventCommandProcessor implements CommandProcessor<SysMenuDomain, SysMenuEventCommand>, ApplicationContextAware {

    @Override
    public List<DomainEvent> process(SysMenuDomain domain, SysMenuEventCommand command) {
        String action = command.getEventAction() == null ? ActionDomainEvent.CREATED : command.getEventAction();
        Long entityId = ActionDomainEvent.CREATED.equals(action)
                ? IdTemp.generateId()
                : domain.getMenuId() != null ? domain.getMenuId().value()
                : command.getEntityId() != null ? command.getEntityId() : command.getId();
        if (ActionDomainEvent.CREATED.equals(action)) {
            command.setEntityId(entityId);
            command.setId(entityId);
        }
        SysMenuEvent event = new SysMenuEvent();
        event.setAction(action);
        if (ActionDomainEvent.CREATED.equals(action) || ActionDomainEvent.UPDATED.equals(action)) {
            Integer menuType = command.getMenuType();
            if (menuType == null) {
                throw new MenuTypeNullException();
            }
            Catalog catalog = new Catalog(command.getRedirect());
            Menu menu = new Menu(command.getPath(), command.getComponent(), command.getAffixTab(),
                    command.getNoBasicLayout(), command.getEmbedded());
            String permission;
            String api;
            if (menuType == 3) {
                Button button = new Button(command.getPermission(), command.getApi());
                permission = button.permission();
                api = button.api();
            } else if (ActionDomainEvent.UPDATED.equals(action) && domain.getButton() != null) {
                permission = domain.getButton().permission();
                api = domain.getButton().api();
            } else {
                permission = null;
                api = null;
            }
            event.setParentId(command.getParentId());
            event.setDepth(ActionDomainEvent.CREATED.equals(action) ? command.getDepth()
                    : command.getDepth() != null ? command.getDepth() : domain.getDepth());
            event.setTreePath(ActionDomainEvent.CREATED.equals(action)
                    ? buildTreePath(command.getParentTreePath(), entityId)
                    : command.getTreePath());
            event.setName(command.getName());
            event.setMenuRedirect(catalog.menuRedirect());
            event.setMenuPath(menu.menuPath());
            event.setComponent(menu.component());
            event.setAffixTab(menu.affixTab());
            event.setNoBasicLayout(menu.noBasicLayout());
            event.setEmbedded(menu.embedded());
            event.setPermission(permission);
            event.setApi(api);
            event.setSortOrder(command.getOrder());
            event.setTitle(command.getTitle());
            event.setIcon(command.getIcon());
            event.setMenuType(menuType);
            event.setVisible(command.getVisible());
            event.setMenuStatus(command.getMenuStatus());
            event.setDeptId(command.getDeptId());
            event.setDeleteStatus(domain.getDeleteStatus() != null ? domain.getDeleteStatus() : Boolean.FALSE);
        } else {
            if (domain.getName() == null && domain.getMenuExtendInfo() == null) {
                throw new IllegalArgumentException("menu not found: " + entityId);
            }
            event.setParentId(domain.getParentId() == null ? null : domain.getParentId().value());
            event.setDepth(domain.getDepth());
            event.setTreePath(domain.getTreePath());
            event.setName(domain.getName());
            event.setMenuRedirect(domain.getCatalog() == null ? null : domain.getCatalog().menuRedirect());
            event.setMenuPath(domain.getMenu() == null ? null : domain.getMenu().menuPath());
            event.setComponent(domain.getMenu() == null ? null : domain.getMenu().component());
            event.setAffixTab(domain.getMenu() == null ? null : domain.getMenu().affixTab());
            event.setNoBasicLayout(domain.getMenu() == null ? null : domain.getMenu().noBasicLayout());
            event.setEmbedded(domain.getMenu() == null ? null : domain.getMenu().embedded());
            event.setPermission(domain.getButton() == null ? null : domain.getButton().permission());
            event.setApi(domain.getButton() == null ? null : domain.getButton().api());
            event.setSortOrder(domain.getMenuExtendInfo() == null ? null : domain.getMenuExtendInfo().order());
            event.setTitle(domain.getMenuExtendInfo() == null ? null : domain.getMenuExtendInfo().title());
            event.setIcon(domain.getMenuExtendInfo() == null ? null : domain.getMenuExtendInfo().icon());
            event.setMenuType(domain.getMenuExtendInfo() == null ? null : domain.getMenuExtendInfo().menuType());
            event.setVisible(domain.getMenuExtendInfo() == null ? null : domain.getMenuExtendInfo().visible());
            event.setMenuStatus(domain.getMenuExtendInfo() == null ? null : domain.getMenuExtendInfo().menuStatus());
            event.setDeptId(domain.getDeptId());
            event.setDeleteStatus(ActionDomainEvent.DELETED.equals(action) ? Boolean.TRUE
                    : ActionDomainEvent.RESTORED.equals(action) ? Boolean.FALSE
                    : domain.getDeleteStatus() != null ? domain.getDeleteStatus() : Boolean.FALSE);
        }
        event.setEventId(IdTemp.generateId());
        event.setEntityId(entityId);
        event.setEventTime(LocalDateTime.now());
        event.setEventType(event.getClass().getSimpleName());
        event.setSequenceNo(domain.nextSequenceNo());
        event.setRequestId(command.getRequestId());
        return List.of(event);
    }

    private String buildTreePath(String parentTreePath, Long id) {
        if (parentTreePath == null) {
            return null;
        }
        String base = parentTreePath.endsWith("/") ? parentTreePath : parentTreePath + "/";
        String candidate = base + id + "/";
        return candidate.length() <= 500 ? candidate : null;
    }

    @Override
    public void setApplicationContext(@NonNull ApplicationContext applicationContext) throws BeansException {
        CommandProcessorRegister.registerCommandProcessor(SysMenuEventCommand.class, this);
    }
}
