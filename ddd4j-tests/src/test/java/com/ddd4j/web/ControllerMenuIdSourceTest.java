package com.ddd4j.web;

import com.ddd4j.application.service.permissionColumn.ColumnScopedPageResponse;
import com.ddd4j.application.service.permissionMenu.MenuIdFromRequestPathResolver;
import com.ddd4j.application.service.permissionMenu.MenuIdRequestFilter;
import com.ddd4j.application.service.user.SysUserCommandService;
import com.ddd4j.application.service.user.SysUserQueryService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.reactive.WebFluxTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.config.web.server.ServerHttpSecurity;
import org.springframework.security.web.server.SecurityWebFilterChain;
import org.springframework.test.web.reactive.server.WebTestClient;
import org.springframework.web.reactive.function.BodyInserters;
import reactor.core.publisher.Mono;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * 任务表序号 4（F9 验收）：控制器侧坐标只认请求属性，`X-Menu-Id` 请求头不再被读取。
 * <p>这一条必须在真控制器 + 真过滤器 + 真参数解析上跑（打样 §3.7 的教训：`@WebFluxTest` 的
 * controllers 别名不映射，得再 {@code @Import} 控制器本体），因为它证的正是
 * {@code @RequestAttribute(required = false)} 与 WebFlux 默认参数解析的优先级 ——
 * 光看代码看不出来，跑不通报错形式也难查。
 * <p>反查器与两个服务都是桩：不连库、不起完整应用。
 */
@WebFluxTest(SysUserController.class)
@Import({SysUserController.class, ControllerMenuIdSourceTest.TestHttpConfiguration.class})
@DisplayName("F9 控制器取坐标：属性来源、伪造请求头无效、反查不到为 null")
class ControllerMenuIdSourceTest {

    private static final Long USER_PAGE_MENU_ID = 1751801727046000L;

    private static final Map<String, Object> PAGE_BODY = Map.of("pageNum", 1, "pageSize", 10);

    @Autowired
    private WebTestClient client;

    @Autowired
    private SysUserQueryService sysUserQueryService;

    @Autowired
    private MenuIdFromRequestPathResolver menuIdFromRequestPathResolver;

    @BeforeEach
    void stubIndex() {
        Mockito.reset(sysUserQueryService);
        Mockito.when(sysUserQueryService.index(Mockito.any(), Mockito.any()))
                .thenReturn(Mono.just(new ColumnScopedPageResponse(List.of(), 0, 1, 10,
                        true, null, null)));
    }

    @Configuration(proxyBeanMethods = false)
    static class TestHttpConfiguration {

        @Bean
        SysUserQueryService sysUserQueryService() {
            return Mockito.mock(SysUserQueryService.class);
        }

        @Bean
        SysUserCommandService sysUserCommandService() {
            return Mockito.mock(SysUserCommandService.class);
        }

        @Bean
        MenuIdFromRequestPathResolver menuIdFromRequestPathResolver() {
            MenuIdFromRequestPathResolver resolver = Mockito.mock(MenuIdFromRequestPathResolver.class);
            Mockito.when(resolver.resolve(Mockito.anyString())).thenReturn(Mono.just(USER_PAGE_MENU_ID));
            return resolver;
        }

        @Bean
        MenuIdRequestFilter menuIdRequestFilter(MenuIdFromRequestPathResolver resolver) {
            return new MenuIdRequestFilter(resolver);
        }

        @Bean
        SecurityWebFilterChain columnScopeSpikeSecurityChain(ServerHttpSecurity http) {
            return http.csrf(ServerHttpSecurity.CsrfSpec::disable)
                    .authorizeExchange(exchange -> exchange.anyExchange().permitAll())
                    .build();
        }
    }

    @Test
    @DisplayName("不带任何请求头：控制器仍拿到服务端反查出的页面坐标")
    void indexUsesServerDerivedMenuId() {
        post("/sys/user/index", null);

        assertEquals(USER_PAGE_MENU_ID, capturedMenuId(), "属性没接到控制器，说明 @RequestAttribute 没生效");
    }

    @Test
    @DisplayName("伪造 X-Menu-Id 请求头：值被完全忽略，坐标仍是服务端反查结果")
    void spoofedHeaderDoesNotChangeCoordinate() {
        post("/sys/user/index", "999");

        assertEquals(USER_PAGE_MENU_ID, capturedMenuId(),
                "请求头还能影响坐标就等于 X-Menu-Id 没删干净（伪造按钮 id 可放大行范围）");
    }

    @Test
    @DisplayName("反查不到归属：坐标为 null 且请求照常返回（走既有兜底，不是 500）")
    void unresolvedPathBindsNull() {
        Mockito.when(menuIdFromRequestPathResolver.resolve(Mockito.anyString())).thenReturn(Mono.empty());

        post("/sys/user/index", "1751962317100000");

        assertNull(capturedMenuId(), "反查不到时应留 null，由行范围 fail-closed / 列范围 api 反查兜底");
    }

    private void post(String uri, String spoofedHeader) {
        var spec = client.post().uri(uri).contentType(MediaType.APPLICATION_JSON);
        if (spoofedHeader != null) {
            spec = spec.header("X-Menu-Id", spoofedHeader);
        }
        spec.body(BodyInserters.fromValue(PAGE_BODY))
                .exchange()
                .expectStatus().isOk();
    }

    private Long capturedMenuId() {
        ArgumentCaptor<Long> menuIds = ArgumentCaptor.forClass(Long.class);
        Mockito.verify(sysUserQueryService).index(menuIds.capture(), Mockito.any());
        return menuIds.getValue();
    }
}
