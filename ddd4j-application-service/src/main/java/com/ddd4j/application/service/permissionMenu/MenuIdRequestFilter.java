package com.ddd4j.application.service.permissionMenu;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;

/**
 * 把"本次请求属于哪个页面菜单"写进请求属性（key {@value #MENU_ID_ATTRIBUTE}），
 * 供控制器以 {@code @RequestAttribute} 取用 —— 这是 {@code X-Menu-Id} 请求头的替代机制（F9）。
 * <p>值由 {@link MenuIdFromRequestPathResolver} 按请求路径反查 {@code sys_menu} 得出，客户端无法参与；
 * 反查不到（路径未登记、归属不唯一、父节点非存活页面）时<b>不写属性</b>，控制器拿到 null，
 * 后续口径与既有一致：行范围 fail-closed 空结果、列范围按 api 反查或 fail-open。
 * <p>不加 {@code @Order}：默认最低优先级，排在安全过滤链之后，因此鉴权不通过的请求不会触发这次反查。
 * <p>注册方式是 {@link MenuIdRequestFilterConfiguration} 里的 {@code @Bean}（不是 {@code @Component}）：
 * {@code @WebFluxTest} 切片会把 {@code WebFilter} 类型的组件扫进来、却不扫 {@code @Service}，
 * 用 {@code @Component} 会让既有控制器切片用例（如 {@code GenTableControllerTest}）因为拿不到反查器而加载失败。
 * <p>反查本身出错（库故障）只记 WARN 后放行，不在过滤器里把请求炸成 500。
 */
@Slf4j
@RequiredArgsConstructor
public class MenuIdRequestFilter implements WebFilter {

    /**
     * 请求属性 key：当前请求所属页面菜单 id（{@code menu_type = 2}）。
     */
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
