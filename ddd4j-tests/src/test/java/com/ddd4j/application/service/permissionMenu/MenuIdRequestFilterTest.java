package com.ddd4j.application.service.permissionMenu;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;

import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 任务表序号 4（F9）：请求属性是行列两侧唯一的坐标来源，客户端请求头不再参与。
 * <p>不起 Spring 上下文：过滤器只做"反查 → 写属性 → 放行"三件事，用 MockServerWebExchange
 * 与桩反查器即可验完三条口径（反查到 / 反查不到 / 反查报错）。
 * <p>链一律用 {@link Mono#defer}：真链是 {@code DefaultWebFilterChain}（内部 defer），
 * 直接给个同步执行的 lambda 会在属性写入之前就跑完，测出假阴性。
 */
@DisplayName("F9 请求属性写入：反查结果进属性，反查不到或报错都不拦请求")
class MenuIdRequestFilterTest {

    private static final Long PAGE_ID = 1751801727046000L;

    private final MenuIdFromRequestPathResolver resolver = Mockito.mock(MenuIdFromRequestPathResolver.class);

    private final MenuIdRequestFilter filter = new MenuIdRequestFilter(resolver);

    @Test
    @DisplayName("反查到唯一页面归属：按请求路径反查，并把 id 写进请求属性")
    void writesResolvedMenuIdIntoAttribute() {
        Mockito.when(resolver.resolve("/sys/user/index")).thenReturn(Mono.just(PAGE_ID));
        MockServerWebExchange exchange = exchange("/sys/user/index");
        AtomicReference<Object> menuIdInAttribute = new AtomicReference<>();

        filter.filter(exchange, deferred(menuIdInAttribute)).block();

        assertEquals(PAGE_ID, menuIdInAttribute.get(),
                "控制器侧 @RequestAttribute 取的就是这个属性，取不到就等于坐标丢失");
        Mockito.verify(resolver).resolve("/sys/user/index");
    }

    @Test
    @DisplayName("反查不到（路径未登记 / 归属不唯一）：不写属性，请求照常放行到底")
    void leavesAttributeAbsentWhenUnresolved() {
        Mockito.when(resolver.resolve(Mockito.anyString())).thenReturn(Mono.empty());
        MockServerWebExchange exchange = exchange("/sys/userPost/index");
        AtomicReference<Object> menuIdInAttribute = new AtomicReference<>("未赋值");
        AtomicReference<Boolean> chained = new AtomicReference<>(false);

        filter.filter(exchange, deferred(menuIdInAttribute, chained)).block();

        assertNull(menuIdInAttribute.get(), "反查不到就不能留任何坐标，控制器拿 null 走既有兜底口径");
        assertEquals(true, chained.get(), "反查不到不等于拦请求，链要照走");
    }

    @Test
    @DisplayName("反查报错（库故障）：只记日志后放行，不在过滤器里把请求炸成 500")
    void swallowsResolverErrorAndContinuesChain() {
        Mockito.when(resolver.resolve(Mockito.anyString()))
                .thenReturn(Mono.error(new IllegalStateException("r2dbc down")));
        MockServerWebExchange exchange = exchange("/sys/user/index");
        AtomicReference<Object> menuIdInAttribute = new AtomicReference<>("未赋值");
        AtomicReference<Boolean> chained = new AtomicReference<>(false);

        filter.filter(exchange, deferred(menuIdInAttribute, chained)).block();

        assertTrue(chained.get());
        assertNull(menuIdInAttribute.get());
    }

    private static WebFilterChain deferred(AtomicReference<Object> menuIdSink,
                                           AtomicReference<Boolean> chained) {
        return ex -> Mono.defer(() -> {
            menuIdSink.set(ex.getAttribute(MenuIdRequestFilter.MENU_ID_ATTRIBUTE));
            if (chained != null) {
                chained.set(true);
            }
            return Mono.empty();
        });
    }

    private static WebFilterChain deferred(AtomicReference<Object> menuIdSink) {
        return deferred(menuIdSink, null);
    }

    private static MockServerWebExchange exchange(String path) {
        return MockServerWebExchange.from(MockServerHttpRequest.post(path).build());
    }
}
