package com.ddd4j.web.config;

import com.ddd4j.domain.datasource.Command;
import com.ddd4j.domain.datasource.DataSourceRoute;
import com.ddd4j.domain.datasource.Query;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.reactive.result.method.annotation.RequestMappingHandlerMapping;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;

@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
@RequiredArgsConstructor
public class DataSourceRouteWebFilter implements WebFilter {

    private final ObjectProvider<RequestMappingHandlerMapping> handlerMappingProvider;

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        return resolveRoute(exchange)
                .flatMap(route -> chain.filter(exchange)
                        .contextWrite(context -> context.put(DataSourceRoute.CONTEXT_KEY, route)));
    }

    private Mono<String> resolveRoute(ServerWebExchange exchange) {
        RequestMappingHandlerMapping mapping = handlerMappingProvider.getIfAvailable();
        if (mapping == null) {
            return Mono.just(DataSourceRoute.READ);
        }
        return mapping.getHandler(exchange)
                .map(this::routeOf)
                .defaultIfEmpty(DataSourceRoute.READ)
                .onErrorResume(error -> Mono.just(DataSourceRoute.READ));
    }

    private String routeOf(Object handler) {
        if (!(handler instanceof HandlerMethod handlerMethod)) {
            return DataSourceRoute.READ;
        }
        if (AnnotatedElementUtils.hasAnnotation(handlerMethod.getMethod(), Command.class)) {
            return DataSourceRoute.WRITE;
        }
        if (AnnotatedElementUtils.hasAnnotation(handlerMethod.getMethod(), Query.class)) {
            return DataSourceRoute.READ;
        }
        return DataSourceRoute.READ;
    }
}
