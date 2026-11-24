package com.ddd4j.application.service.permissionMenu;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 页面坐标过滤器（{@link MenuIdRequestFilter}）的注册处。
 * <p>放在配置类里而不是给过滤器打 {@code @Component}：控制器切片测试会扫进 {@code WebFilter}
 * 组件但不会扫进 {@code @Service} 反查器，用组件扫描注册会把既有切片用例拖成上下文加载失败。
 */
@Configuration(proxyBeanMethods = false)
public class MenuIdRequestFilterConfiguration {

    @Bean
    public MenuIdRequestFilter menuIdRequestFilter(MenuIdFromRequestPathResolver menuIdFromRequestPathResolver) {
        return new MenuIdRequestFilter(menuIdFromRequestPathResolver);
    }
}
