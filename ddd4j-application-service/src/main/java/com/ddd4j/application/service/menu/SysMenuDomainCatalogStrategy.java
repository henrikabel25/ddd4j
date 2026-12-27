package com.ddd4j.application.service.menu;

import com.ddd4j.domain.menu.*;
import org.springframework.stereotype.Component;

@Component
public class SysMenuDomainCatalogStrategy implements SysMenuDomainStrategy {

    @Override
    public boolean check(Integer type) {
        return 1 == type;
    }

    @Override
    public SysMenuDomain handle(String name, Catalog catalog, Menu menu, Button button, MenuExtendInfo menuExtendInfo) {
        SysMenuDomain domain = new SysMenuDomain();
        domain.setName(name);

        Catalog ca = new Catalog(catalog.menuRedirect());
        domain.setCatalog(ca);

        Menu m = new Menu(menu.menuPath(), menu.component(), menu.affixTab(), menu.noBasicLayout(), menu.embedded());
        domain.setMenu(m);

        MenuExtendInfo extendInfo = new MenuExtendInfo(menuExtendInfo.order(), menuExtendInfo.title(), menuExtendInfo.menuType(), menuExtendInfo.icon(), menuExtendInfo.menuStatus(), menuExtendInfo.visible());
        domain.setMenuExtendInfo(extendInfo);
        return domain;
    }
}
