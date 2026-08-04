package com.ddd4j.application.service.menu;

import com.ddd4j.domain.menu.*;
import org.springframework.stereotype.Component;

@Component
public class SysMenuDomainButtonStrategy implements SysMenuDomainStrategy {

    @Override
    public boolean check(Integer type) {
        return 3 == type;
    }

    @Override
    public SysMenuDomain handle(String name, Catalog catalog, Menu menu, Button button, MenuExtendInfo menuExtendInfo) {
        SysMenuDomain domain = new SysMenuDomain();
        domain.setName(name);

        Button bu = new Button(button.permission(), button.api());
        domain.setButton(bu);

        MenuExtendInfo extendInfo = new MenuExtendInfo(menuExtendInfo.order(), menuExtendInfo.menuType(), menuExtendInfo.menuStatus());
        domain.setMenuExtendInfo(extendInfo);
        return domain;
    }
}
