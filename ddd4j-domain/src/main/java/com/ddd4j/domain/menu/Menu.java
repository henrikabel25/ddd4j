package com.ddd4j.domain.menu;

import com.ddd4j.domain.menu.exception.MenuComponentNullException;
import com.ddd4j.domain.menu.exception.MenuPathNullException;
import org.springframework.util.ObjectUtils;

public record Menu(String menuPath, String component, Boolean affixTab, Boolean noBasicLayout, Boolean embedded) {

    public Menu {
//        if (ObjectUtils.isEmpty(menuPath)) {
//            throw new MenuPathNullException();
//        }
//        if (ObjectUtils.isEmpty(component)) {
//            throw new MenuComponentNullException();
//        }
    }
}
