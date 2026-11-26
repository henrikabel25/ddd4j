package com.ddd4j.application.service.permissionMenu;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;

@Slf4j
@RequiredArgsConstructor
public class MenuIdRequestFilter implements WebFilter {

    public static final String MENU_ID_ATTRIBUTE = "menuId";

    private final MenuIdFromRequestPathResolver menuIdFromRequestPathResolver;

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        String path = exchange.getRequest().getPath().value();
        return menuIdFromRequestPathResolver.resolve(path)
                .doOnNext(menuId -> exchange.getAttributes().put(MENU_ID_ATTRIBUTE, menuId))
                .onErrorResume(error -> {
                    log.warn("按请求路径 {} 反查页面菜单失败，本次请求不带页面坐标：cause={}", path, error.toString());
                    return Mono.empty();
                })
                .then(chain.filter(exchange));
    }
}
