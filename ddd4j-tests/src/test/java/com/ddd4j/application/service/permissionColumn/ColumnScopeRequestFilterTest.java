package com.ddd4j.application.service.permissionColumn;

import com.ddd4j.application.service.menu.dto.SysMenuView;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 序号 6 读侧过滤器：作用域只往请求属性上备，且<b>认证链路的接口一律不备</b>（D17）。
 * <p>"登录链路被列权限打断"是这一轮真浏览器跑出来的：{@code getMenuTreeWithPermission} 的
 * {@code path} 被叉 → vben 建不出路由 → 受限账号卡在 "Loading Menu..."。这条必须有用例钉住，
 * 否则下次有人把豁免改成前缀匹配又会静默复发。
 */
@DisplayName("F3 读侧过滤器：业务接口备作用域、登录链路整条豁免、异常与空作用域不备")
class ColumnScopeRequestFilterTest {

    private static final String MENU_CLASS = SysMenuView.class.getName();

    private ScanBaseline scanBaseline;
    private ColumnScopeResolver resolver;
    private ColumnScopeRequestFilter filter;
    private final AtomicReference<ServerWebExchange> passed = new AtomicReference<>();
    private final WebFilterChain chain = exchange -> {
        passed.set(exchange);
        return Mono.empty();
    };

    @BeforeEach
    void setUp() {
        scanBaseline = Mockito.mock(ScanBaseline.class);
        resolver = Mockito.mock(ColumnScopeResolver.class);
        filter = new ColumnScopeRequestFilter(scanBaseline, resolver);
        Mockito.when(scanBaseline.viewClassNamesForPath(Mockito.anyString())).thenReturn(Set.of(MENU_CLASS));
    }

    private ColumnScope scopeWithHiddenPath() {
        return ColumnScope.of(Map.of(MENU_CLASS, Set.of("path")));
    }

    private MockServerWebExchange exchange(String path) {
        MockServerHttpRequest request = MockServerHttpRequest.post(path, "").build();
        return MockServerWebExchange.from(request);
    }

    private ColumnScope run(MockServerWebExchange exchange) {
        StepVerifier.create(filter.filter(exchange, chain)).verifyComplete();
        return exchange.getAttribute(ColumnScope.REQUEST_ATTRIBUTE);
    }

    @Test
    @DisplayName("业务列表接口：作用域备到请求属性上，序列化层据此剔字段")
    void businessPathPutsScopeOnRequest() {
        Mockito.when(resolver.resolveRead(Set.of(MENU_CLASS))).thenReturn(Mono.just(scopeWithHiddenPath()));

        ColumnScope scope = run(exchange("/sys/menu/index"));

        assertEquals(scopeWithHiddenPath().classNames(), scope == null ? Set.of() : scope.classNames());
        assertTrue(scope != null && scope.isHidden(SysMenuView.class, "path"));
        assertEquals("/sys/menu/index", passed.get().getRequest().getURI().getPath());
    }

    @Test
    @DisplayName("登录链路接口：整条豁免，连解析都不发起（前缀匹配会顺手放过 /sys/menu/index）")
    void authChainPathIsFullyExempt() {
        // 真浏览器实测：建路由打的是 /sys/menu/all（api/core/menu.ts getAllMenusApi）
        for (String path : List.of("/sys/menu/all", "/sys/menu/getMenuTreeWithPermission")) {
            ColumnScope scope = run(exchange(path));

            assertNull(scope, path + " 一旦带上作用域，受限账号就再也进不了系统");
            assertEquals(path, passed.get().getRequest().getURI().getPath());
        }
        Mockito.verifyNoInteractions(resolver);
        Mockito.verifyNoInteractions(scanBaseline);
    }

    @Test
    @DisplayName("清单没覆盖的路径：不设属性、原样输出（C-3 fail-open）")
    void unscannedPathWritesEverything() {
        Mockito.when(scanBaseline.viewClassNamesForPath("/actuator/health")).thenReturn(Set.of());

        assertNull(run(exchange("/actuator/health")));
        Mockito.verifyNoInteractions(resolver);
    }

    @Test
    @DisplayName("解析异常不阻断请求，也不设属性（本次响应不屏蔽）")
    void resolverFailureStillPassesThrough() {
        Mockito.when(resolver.resolveRead(Mockito.anySet()))
                .thenReturn(Mono.error(new IllegalStateException("缓存挂了")));

        assertNull(run(exchange("/sys/menu/index")));
        assertTrue(passed.get().getRequest().getURI().getPath().equals("/sys/menu/index"));
    }

    @Test
    @DisplayName("空作用域（没配过规则）不设属性，与「无规则＝全可见」同效")
    void emptyScopeIsNotPutOnRequest() {
        Mockito.when(resolver.resolveRead(Mockito.anySet())).thenReturn(Mono.just(ColumnScope.none()));

        assertNull(run(exchange("/sys/menu/index")));
    }
}
