package com.ddd4j.application.service.permissionColumn;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;

import java.util.Set;

@Slf4j
@RequiredArgsConstructor
public class ColumnScopeRequestFilter implements WebFilter {

    private static final Set<String> AUTH_CHAIN_EXEMPT_PATHS = Set.of(
            "/sys/menu/all",
            "/sys/menu/getMenuTreeWithPermission");

    private final ScanBaseline scanBaseline;

    private final ColumnScopeResolver columnScopeResolver;

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        String path = exchange.getRequest().getURI().getPath();
        if (AUTH_CHAIN_EXEMPT_PATHS.contains(path)) {
            return chain.filter(exchange);
        }
        Set<String> classNames = scanBaseline.viewClassNamesForPath(path);
        if (classNames.isEmpty()) {
            return chain.filter(exchange);
        }
        return columnScopeResolver.resolveRead(classNames)
                .doOnNext(scope -> {
                    if (!scope.isEmpty()) {
                        exchange.getAttributes().put(ColumnScope.REQUEST_ATTRIBUTE, scope);
                    }
                })
                .onErrorResume(e -> {
                    log.warn("列权限作用域解析异常，本次响应不做任何屏蔽：path={}, cause={}", path, e.toString());
                    return Mono.empty();
                })
                .then(chain.filter(exchange));
    }
}
