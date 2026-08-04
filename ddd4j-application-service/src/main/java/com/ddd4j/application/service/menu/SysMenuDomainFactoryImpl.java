package com.ddd4j.application.service.menu;

import com.ddd4j.domain.menu.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
@RequiredArgsConstructor
public class SysMenuDomainFactoryImpl implements SysMenuDomainFactory {

    private final List<SysMenuDomainStrategy> strategies;

    @Override
    public SysMenuDomain create(MenuId parentId, String name, Catalog catalog, Menu menu, Button button, MenuExtendInfo menuExtendInfo, Long deptId) {
        SysMenuDomain domain = new SysMenuDomain();

        for (SysMenuDomainStrategy strategy : strategies) {
            if (strategy.check(menuExtendInfo.menuType())) {
                domain = strategy.handle(name, catalog, menu, button, menuExtendInfo);
            }
        }

        domain.setParentId(parentId);

        domain.setDeptId(deptId);
        domain.setDeleteStatus(false);
        return domain;
    }
}
