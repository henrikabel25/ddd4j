package com.ddd4j.web;

import com.ddd4j.application.service.permissionColumn.PermissionColumnPreviewService;
import com.ddd4j.application.service.permissionColumn.PermissionColumnRuleApplicationService;
import com.ddd4j.application.service.permissionColumn.PermissionColumnRuleQueryService;
import com.ddd4j.application.service.permissionColumn.StaleRulesApplicationService;
import com.ddd4j.application.service.permissionColumn.StaleRulesQueryService;
import com.ddd4j.application.service.permissionMenu.MenuIdFromRequestPathResolver;
import com.ddd4j.application.service.permissionMenu.MenuIdRequestFilter;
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

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

@WebFluxTest(PermissionColumnRuleController.class)
@Import({PermissionColumnRuleController.class, ControllerMenuIdSourceTest.TestHttpConfiguration.class})
@DisplayName("F9 控制台取坐标：属性来源、伪造请求头无效、反查不到为 null")
class ControllerMenuIdSourceTest {

    private static final Long PAGE_MENU_ID = 1751801727046000L;

    private static final Map<String, Object> BODY = Map.of(
            "targetClass", "com.ddd4j.application.service.dict.dto.SysDictView",
            "action", "UPDATE",
            "subjectKey", "role:1",
            "version", "1");

    @Autowired
    private WebTestClient client;

    @Autowired
    private PermissionColumnRuleApplicationService commandService;

    @Autowired
    private MenuIdFromRequestPathResolver menuIdFromRequestPathResolver;

    @BeforeEach
    void stubSave() {
        Mockito.reset(commandService, menuIdFromRequestPathResolver);
        Mockito.when(menuIdFromRequestPathResolver.resolve(Mockito.anyString())).thenReturn(Mono.just(PAGE_MENU_ID));
        Mockito.when(commandService.saveByMenu(Mockito.any(), Mockito.any())).thenReturn(Mono.empty());
    }

    @Configuration(proxyBeanMethods = false)
    static class TestHttpConfiguration {

        @Bean
        PermissionColumnRuleQueryService permissionColumnRuleQueryService() {
            return Mockito.mock(PermissionColumnRuleQueryService.class);
        }

        @Bean
        PermissionColumnRuleApplicationService permissionColumnRuleApplicationService() {
            return Mockito.mock(PermissionColumnRuleApplicationService.class);
        }

        @Bean
        PermissionColumnPreviewService permissionColumnPreviewService() {
            return Mockito.mock(PermissionColumnPreviewService.class);
        }

        @Bean
        StaleRulesQueryService staleRulesQueryService() {
            return Mockito.mock(StaleRulesQueryService.class);
        }

        @Bean
        StaleRulesApplicationService staleRulesApplicationService() {
            return Mockito.mock(StaleRulesApplicationService.class);
        }

        @Bean
        MenuIdFromRequestPathResolver menuIdFromRequestPathResolver() {
            return Mockito.mock(MenuIdFromRequestPathResolver.class);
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
    @DisplayName("不带任何请求头：控制台仍拿到服务端反查出的页面坐标")
    void saveUsesServerDerivedMenuId() {
        post(null);

        assertEquals(PAGE_MENU_ID, capturedMenuId(), "属性没接到控制器，说明 @RequestAttribute 没生效");
    }

    @Test
    @DisplayName("伪造 X-Menu-Id 请求头：值被完全忽略，坐标仍是服务端反查结果")
    void spoofedHeaderDoesNotChangeCoordinate() {
        post("999");

        assertEquals(PAGE_MENU_ID, capturedMenuId(),
                "请求头还能影响坐标就等于 X-Menu-Id 没删干净（伪造按钮 id 可放大行范围）");
    }

    @Test
    @DisplayName("反查不到归属：坐标为 null 且请求照常返回（走既有兜底，不是 500）")
    void unresolvedPathBindsNull() {
        Mockito.when(menuIdFromRequestPathResolver.resolve(Mockito.anyString())).thenReturn(Mono.empty());

        post("1751962317100000");

        assertNull(capturedMenuId(), "反查不到时应留 null，由行范围 fail-closed / 列范围 api 反查兜底");
    }

    private void post(String spoofedHeader) {
        var spec = client.post().uri("/permissionColumn/permissionColumn/saveByMenu")
                .contentType(MediaType.APPLICATION_JSON);
        if (spoofedHeader != null) {
            spec = spec.header("X-Menu-Id", spoofedHeader);
        }
        spec.body(BodyInserters.fromValue(BODY))
                .exchange()
                .expectStatus().isOk();
    }

    private Long capturedMenuId() {
        ArgumentCaptor<Long> menuIds = ArgumentCaptor.forClass(Long.class);
        Mockito.verify(commandService).saveByMenu(menuIds.capture(), Mockito.any());
        return menuIds.getValue();
    }
}
