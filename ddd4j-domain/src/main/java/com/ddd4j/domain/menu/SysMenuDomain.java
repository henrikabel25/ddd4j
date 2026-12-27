package com.ddd4j.domain.menu;

import com.ddd4j.domain.AbstractEventSourcingAggregateRoot;
import com.ddd4j.domain.menu.event.SysMenuEvent;
import lombok.Data;
import lombok.EqualsAndHashCode;

@EqualsAndHashCode(callSuper = true)
@Data
public class SysMenuDomain extends AbstractEventSourcingAggregateRoot {

    private MenuId menuId;

    private MenuId parentId;

    private Integer depth;

    private String treePath;

    private String name;

    private Catalog catalog;

    private Menu menu;

    private Button button;

    private AdvancedOptions advancedOptions;

    private MenuExtendInfo menuExtendInfo;

    public void create() {
    }

    public void update(MenuId parentId,
                       String name,
                       Catalog catalog,
                       Menu menu,
                       Button button,
                       MenuExtendInfo menuExtendInfo, Long deptId) {
        this.parentId = parentId;
        this.name = name;
        this.catalog = catalog;
        this.menu = menu;
        this.button = button;
        this.menuExtendInfo = menuExtendInfo;
        super.setDeptId(deptId);
    }

    public void delete() {
        super.setDeleteStatus(true);
    }

    public void restore() {
        super.setDeleteStatus(false);
    }

    public void apply(SysMenuEvent event) {
        this.menuId = new MenuId(event.getEntityId());
        this.parentId = event.getParentId() == null ? null : new MenuId(event.getParentId());
        this.depth = event.getDepth();
        this.treePath = event.getTreePath();
        this.name = event.getName();
        this.catalog = new Catalog(event.getMenuRedirect());
        this.menu = new Menu(event.getMenuPath(), event.getComponent(), event.getAffixTab(),
                event.getNoBasicLayout(), event.getEmbedded());
        this.button = event.getPermission() == null ? null : new Button(event.getPermission(), event.getApi());
        this.menuExtendInfo = new MenuExtendInfo(event.getSortOrder(), event.getTitle(), event.getIcon(),
                event.getMenuType(), event.getVisible(), event.getMenuStatus());
        super.setDeptId(event.getDeptId());
        super.setDeleteStatus(event.getDeleteStatus() != null ? event.getDeleteStatus() : false);
    }
}
