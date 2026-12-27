package com.ddd4j.application.service.permissionMenu;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.MessageSource;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;

import java.util.Locale;

@Slf4j
@Order(Ordered.LOWEST_PRECEDENCE - 100)
@RequiredArgsConstructor
public class MenuIdRequestFilter implements WebFilter {

    public static final String MENU_ID_ATTRIBUTE = "menuId";

    private final MenuIdFromRequestPathResolver menuIdFromRequestPathResolver;

    @Autowired(required = false)
    private MessageSource messageSource;

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        String path = exchange.getRequest().getPath().value();
        return menuIdFromRequestPathResolver.resolve(path)
                .doOnNext(menuId -> exchange.getAttributes().put(MENU_ID_ATTRIBUTE, menuId))
                .onErrorResume(error -> {
                    log.warn(message("log.permissionMenu.filter.resolveFailed", path), error);
                    return Mono.empty();
                })
                .then(chain.filter(exchange));
    }

    private String message(String key, Object... args) {
        if (messageSource == null) {
            return key;
        }
        return messageSource.getMessage(key, args, (Locale) null);
    }
}
