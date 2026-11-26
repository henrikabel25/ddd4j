package com.ddd4j.application.service.permissionMenu;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
public class MenuIdRequestFilterConfiguration {

    @Bean
    public MenuIdRequestFilter menuIdRequestFilter(MenuIdFromRequestPathResolver menuIdFromRequestPathResolver) {
        return new MenuIdRequestFilter(menuIdFromRequestPathResolver);
    }
}
