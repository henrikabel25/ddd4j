package com.ddd4j.application.service.permissionMenu;

import com.ddd4j.infrastructure.persistence.entity.SysMenuEntity;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.r2dbc.core.R2dbcEntityTemplate;
import org.springframework.data.relational.core.query.Criteria;
import org.springframework.data.relational.core.query.Query;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 按请求路径反查所属页面菜单 id（行列两侧的坐标都由它得出，替代已删除的 {@code X-Menu-Id} 请求头）。
 * <p>坐标不再由客户端上报：本类只认 {@code sys_menu} 里按钮行登记的 {@code api} 与其父页面，
 * 调用方拿到的是服务端事实，伪造请求头不再能改变判定结果。
 * <p>口径与 {@code EntityGroupResolver} 的 D7 反查一致：一个接口只能归属唯一一个存活页面
 * （实测 108 个带 api 的按钮 108 个唯一归属）。判不出唯一归属（该路径没有对应按钮、跨多个父节点、
 * 父节点不是存活页面）一律返回 {@code Mono.empty()}，<b>不猜一个</b>；由调用方决定后续口径。
 * <p>只读：不写库、不写缓存，故菜单改动即时生效。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MenuIdFromRequestPathResolver {

    /**
     * 菜单节点类型：页面（行/列权限坐标唯一合法的挂载节点）。
     */
    private static final int MENU_TYPE_PAGE = 2;

    /**
     * 菜单节点类型：按钮（接口路径的登记节点）。
     */
    private static final int MENU_TYPE_BUTTON = 3;

    private final R2dbcEntityTemplate r2dbcEntityTemplate;

    /**
     * 请求路径 → 所属页面菜单 id。
     *
     * @param requestPath 请求路径原文（如 {@code /sys/user/index}），允许 null/空白
     * @return 唯一归属的页面 id；归属不唯一或该路径未登记为任何按钮的接口时为 {@code Mono.empty()}
     */
    public Mono<Long> resolve(String requestPath) {
        String api = normalize(requestPath);
        if (api == null) {
            return Mono.empty();
        }
        return loadButtons(api)
                .collectList()
                .flatMap(buttons -> {
                    Long pageId = onlyParentId(api, buttons);
                    return pageId == null ? Mono.empty() : requireLivePage(pageId);
                });
    }

    /**
     * 路径规范化：trim，空白与 null 规范化不出为 null（与列侧 {@code normalizeApi} 同口径，
     * 本类只处理 {@code ServerWebExchange} 取出的纯路径，不带 HTTP 方法前缀，故不剥前缀）。
     */
    public static String normalize(String requestPath) {
        if (requestPath == null) {
            return null;
        }
        String api = requestPath.trim();
        return api.isEmpty() ? null : api;
    }

    /**
     * 登记该路径的按钮里，父节点是否恰好只有一个；0 个或多个都返回 null（多个另记 WARN）。
     * 本方法只判"归属是否单值"，不校验父节点是不是存活页面（那是 {@link #resolve(String)} 的下一步）。
     */
    public static Long onlyParentId(String api, List<SysMenuEntity> buttons) {
        Set<Long> parentIds = buttons.stream()
                .map(SysMenuEntity::getParentId)
                .filter(Objects::nonNull)
                .collect(Collectors.toCollection(LinkedHashSet::new));
        if (parentIds.isEmpty()) {
            return null;
        }
        if (parentIds.size() > 1) {
            log.warn("接口路径 {} 归属 {} 个父节点，单值前提被破坏，按反查不到处理（不猜坐标）", api, parentIds.size());
            return null;
        }
        return parentIds.iterator().next();
    }

    private Flux<SysMenuEntity> loadButtons(String api) {
        return r2dbcEntityTemplate.select(SysMenuEntity.class)
                .matching(Query.query(Criteria.where("api").is(api)
                        .and("menuType").is(MENU_TYPE_BUTTON)
                        .and("deleteStatus").is(false)))
                .all();
    }

    private Mono<Long> requireLivePage(Long pageId) {
        return r2dbcEntityTemplate.select(SysMenuEntity.class)
                .matching(Query.query(Criteria.where("id").is(pageId)
                        .and("menuType").is(MENU_TYPE_PAGE)
                        .and("deleteStatus").is(false)))
                .exists()
                .flatMap(live -> live ? Mono.just(pageId) : Mono.empty());
    }
}
