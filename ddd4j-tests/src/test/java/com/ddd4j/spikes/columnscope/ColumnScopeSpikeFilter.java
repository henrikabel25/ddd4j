package com.ddd4j.spikes.columnscope;

import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;
import reactor.util.context.Context;

import java.util.Map;
import java.util.Set;

/**
 * 打样里"每请求作用域"的来源：按请求路径决定屏蔽哪些字段，等价于正式实现里
 * 由列权限解析结果决定的那份数据。同时写 exchange 属性与 Reactor 上下文，好比较两条取值路径。
 */
class ColumnScopeSpikeFilter implements WebFilter {

    static final java.util.concurrent.atomic.AtomicBoolean SCOPE_RESOLVED =
            new java.util.concurrent.atomic.AtomicBoolean();

    private static final Map<String, Set<String>> CUSTOMER_SCOPE = Map.of(
            ColumnScopeSpikeFixtures.SpikeCustomer.class.getName(), Set.of("customerPhone"),
            ColumnScopeSpikeFixtures.SpikeOrderItem.class.getName(), Set.of("skuSecret"));

    private static final Map<String, Set<String>> UNRELATED_CLASS_SCOPE = Map.of(
            "com.ddd4j.spikes.columnscope.ColumnScopeSpikeFixtures$NotInPayload",
            Set.of("customerPhone", "skuSecret"));

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        ColumnScopeSpike spike = switch (exchange.getRequest().getPath().value()) {
            case "/spike/column-scope/plain", "/spike/column-scope/mono" -> new ColumnScopeSpike(CUSTOMER_SCOPE);
            case "/spike/column-scope/other-class" -> new ColumnScopeSpike(UNRELATED_CLASS_SCOPE);
            default -> null;
        };
        if (spike == null) {
            return chain.filter(exchange);
        }
        SCOPE_RESOLVED.set(true);
        exchange.getAttributes().put(ColumnScopeSpike.CONTEXT_KEY, spike);
        return chain.filter(exchange).contextWrite(Context.of(ColumnScopeSpike.CONTEXT_KEY, spike));
    }
}
