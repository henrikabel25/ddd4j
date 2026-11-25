package com.ddd4j.application.service.permissionColumn;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;

import java.util.Set;

/**
 * 列权限<b>读侧</b>作用域解析过滤器（生效点①的第一环，F3 / 任务表序号 6）。
 * <p>做三件事：按请求路径在扫描基线里定位"这条接口返回哪些数据类" → 解析当前用户在它们上的屏蔽集 →
 * 把结果放进 {@code exchange.getAttributes()}。真正剔字段的是序列化层（{@link ColumnScopeJacksonSupport}），
 * 本过滤器只负责把作用域备好在请求上，所以 QueryService 侧不需要再有任何调用点。
 *
 * <h2>注册位置＝口径的一部分</h2>
 * 必须排在鉴权<b>之后</b>（{@code SecurityConfig} 里 {@code addFilterAfter(..., AUTHORIZATION)}）：
 * 未登录时 {@code ReactiveSecurityUtils.getCurrentUser()} 直接抛 {@code AccessDeniedException}，
 * 放在鉴权前会把每条匿名请求都变成"解析失败"。放在链路内部注册（不是 {@code @Component}）还有一层原因：
 * WebFilter 型的 Spring bean 会被 Boot 额外注册到全局链上跑第二遍。
 *
 * <h2>不做什么</h2>
 * <ul>
 *   <li>不拦请求、不改状态码：列权限的读侧生效只影响<b>响应体字段</b>；</li>
 *   <li>不写 Reactor Context：打样实测 {@code Jackson2JsonEncoder#getEncodeHints} 能拿到当前请求，
 *       而 {@code request.getAttributes()} 就是 exchange 那份属性，一层属性够用（§3.7 定稿路线）；</li>
 *   <li>不缓存：作用域本身在 {@link ColumnScopeResolver} 里按 {@code col:scope:{userId}:{类名}} 缓存。</li>
 * </ul>
 */
@Slf4j
@RequiredArgsConstructor
public class ColumnScopeRequestFilter implements WebFilter {

    private final ScanBaseline scanBaseline;

    private final ColumnScopeResolver columnScopeResolver;

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        String path = exchange.getRequest().getURI().getPath();
        Set<String> classNames = scanBaseline.viewClassNamesForPath(path);
        if (classNames.isEmpty()) {
            // 静态资源、/auth/login、actuator、以及本轮清单没覆盖到的接口：一个字节都不动（C-3 fail-open）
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
