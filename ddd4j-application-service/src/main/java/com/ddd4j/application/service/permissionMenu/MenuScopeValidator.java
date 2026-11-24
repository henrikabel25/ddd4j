package com.ddd4j.application.service.permissionMenu;

import com.ddd4j.domain.auth.AuthUser;
import com.ddd4j.domain.auth.ReactiveSecurityUtils;
import com.ddd4j.infrastructure.persistence.entity.SysMenuEntity;
import com.ddd4j.infrastructure.persistence.entity.SysRoleEntity;
import com.ddd4j.infrastructure.persistence.r2dbc.PermissionRowRepository;
import com.ddd4j.infrastructure.persistence.r2dbc.SysRoleRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.r2dbc.core.R2dbcEntityTemplate;
import org.springframework.data.relational.core.query.Criteria;
import org.springframework.data.relational.core.query.Query;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.List;

/**
 * 菜单归属校验（Permission 上下文 OHS，核心子域 3，D7）。
 * <p>职责：校验本次请求的页面菜单 id（行、列两侧共用的坐标，现由服务端按请求路径反查得出，
 * 见 {@code MenuIdRequestFilter}）到底是"什么节点"、
 * 以及"当前登录用户有没有资格拿它当坐标"。行列两侧此前只把该 id 当缓存键与查询条件用，
 * <b>从未校验过它</b>——这是 20260723 行权限需求决策 9（"后端校验该 menuId 属于当前用户已授权菜单；
 * 无法解析时该查询返回空（fail-closed），ADMIN 豁免"）的漏实现，本轮补齐。
 * <p>落点包为独立的 {@code permissionMenu}（不放进 {@code permissionColumn}）：本类行列共用，
 * 放在列包里会让 {@code permissionRow} 反向依赖列权限包（契约 C-3 指定）。
 * <b>只读</b>：不写库、不写缓存、不引入新表。
 *
 * <h3>menu_type 的真实取值（测试库 test_ddd_agent_20261116 实测，全部 delete_status=0）</h3>
 * <ul>
 *   <li>{@code 1} = 目录（catalog，见 {@code SysMenuDomainCatalogStrategy#check}：{@code 1 == type}）：5 个</li>
 *   <li>{@code 2} = 页面（menu，见 {@code SysMenuDomainMenuStrategy#check}：{@code 2 == type}）：13 个 ← 唯一合法坐标</li>
 *   <li>{@code 3} = 按钮（button，见 {@code SysMenuDomainButtonStrategy#check}：{@code 3 == type}）：109 个（其中 108 个带 api）</li>
 * </ul>
 * 判定用真实值 {@code 2}，与库内既有写法一致（{@code PermissionRowCommandService} 的
 * {@code MENU_TYPE_MENU = 2}、{@code PermissionRowQueryService} 的 {@code Integer.valueOf(2).equals(m.getMenuType())}、
 * {@code ColumnScopeResolver} 的 {@code .and("menuType").is(3)}）。
 *
 * <h3>为什么要拦按钮/目录 id</h3>
 * 按聚合不变量 2，目录与按钮节点的四个范围列<b>必须为空</b>（设计规定），而
 * {@code RowScopeResolver.merge} 把"四列全空"读成 ALL —— 于是伪造一个按钮 id 就能把受限账号放大到全表。
 * {@link #isAuthorizedForCurrentUser(Long)} 的角色→授权行链路刻意与 {@code RowScopeResolver.doResolve}
 * 逐字符同源，保证<b>对 menu_type=2 的合法输入永不产生新的拒绝</b>（判 false 的充要条件正是 doResolve 自己会返回
 * empty 的那些输入），新增的拒绝面只有"坐标不是页面节点"这一种。
 *
 * <h3>ADMIN 豁免口径</h3>
 * {@link #isAuthorizedForCurrentUser(Long)} 里 ADMIN → {@code true}，写法与两侧现有实现完全一致：
 * 行侧 {@code RowScopeResolver.doResolve} 首行
 * {@code if (roleCodes != null && roleCodes.contains(ADMIN_ROLE_CODE)) return Mono.just(RowScopeResult.all());}，
 * 列侧 {@code ColumnScopeResolver.loadSubjects} 的 {@code roleCodes.contains(ADMIN_ROLE_CODE)} →
 * {@code UserSubjects.admin()}。角色码常量同名同值 {@code "ADMIN"}，角色来源同为
 * {@code AuthUser.getRoles()}（登录态里的角色码），不查库、不重新发明判定。
 * <p>注意 {@link #validate(Long)} 按契约就是两个判定的<b>合取</b>，因此 ADMIN 在"坐标不是页面节点"时
 * 仍为 {@code false}。接入方（{@code RowScopeResolver.resolve} 入口）必须在门禁<b>之前</b>保留
 * doResolve 首行那条 ADMIN 短路，否则 ADMIN 会被本类 fail-closed，违反 V25"豁免不变"
 * （列侧 {@code ColumnScopeResolver} 现有实现的 {@code subjects.admin()} 短路同样先于任何 menuId 判定）。
 *
 * <h3>异常口径</h3>
 * <ul>
 *   <li>参数非法（menuId 为 null）= "解析不出坐标" → {@code false}，不抛异常（fail-closed 由调用方落地）。</li>
 *   <li>无认证主体（{@link ReactiveSecurityUtils#getCurrentUser()} 以 {@code AccessDeniedException} 结束）
 *       → {@code false}（决策 9"无法解析时该查询返回空"）。</li>
 *   <li>数据库读失败<b>不吞</b>，原样向上抛：吞掉会把"库故障"伪装成"该用户无权限"，
 *       与 {@code EntityGroupResolver} 同口径（fail-open/fail-closed 是调用方的语义，不是本类的）。</li>
 * </ul>
 * 三个方法均保证发射恰好一个 Boolean（不会空完成），调用方可直接 {@code flatMap} 而不必兜 empty。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MenuScopeValidator {

    /**
     * 菜单节点类型：页面（menu_type=2），行/列权限坐标唯一合法的挂载节点（D1/D3/D7）。
     */
    private static final int MENU_TYPE_PAGE = 2;

    /**
     * ADMIN 角色码：常量名与值与 {@code RowScopeResolver} / {@code ColumnScopeResolver} 完全一致。
     */
    private static final String ADMIN_ROLE_CODE = "ADMIN";

    private final R2dbcEntityTemplate r2dbcEntityTemplate;

    private final SysRoleRepository sysRoleRepository;

    private final PermissionRowRepository permissionRowRepository;

    /**
     * 菜单必须是页面节点（{@code menu_type = 2}）且未删除。
     * <p>目录（1）、按钮（3）、不存在的 id、已软删的节点、null 一律 {@code false}；不含任何角色语义
     * （ADMIN 与否都不影响本方法——节点类型是客观事实，豁免只作用于授权判定，见类注释）。
     *
     * @param menuId 页面菜单 id（服务端按请求路径反查得出）
     * @return 恰好一个 Boolean：该 id 是否为存活的页面节点
     */
    public Mono<Boolean> isPageNode(Long menuId) {
        if (menuId == null) {
            return Mono.just(false);
        }
        // 注意：Criteria#is(null) 会抛 "Value must not be null"，故 null 必须在上游短路掉（同 RowScopeResolver 注释）
        return r2dbcEntityTemplate.select(SysMenuEntity.class)
                .matching(Query.query(Criteria.where("id").is(menuId)
                        .and("menuType").is(MENU_TYPE_PAGE)
                        .and("deleteStatus").is(false)))
                .exists()
                .defaultIfEmpty(false);
    }

    /**
     * 当前登录用户在该菜单上是否有 {@code permission_row} 授权行（ADMIN 豁免）。
     * <p>判定链路与 {@code RowScopeResolver.doResolve} 同源同序，以确保"合法页面坐标永不新增拒绝"：
     * {@code AuthUser.getRoles()} → ADMIN 短路 {@code true} → 角色码经
     * {@code sysRoleRepository.findByRoleCodeAndDeleteStatusFalse} 换角色 id（无有效角色 → {@code false}）→
     * {@code permissionRowRepository.findByRoleIdInAndMenuIdAndDeleteStatus(roleIds, menuId, false)} 是否存在。
     * <p>"存在授权行"只看行本身是否存在，<b>不看</b>四个范围列的内容——范围语义（全空 = ALL、并集展开）
     * 一律留给 {@code doResolve}/{@code merge}，本类不重复实现（§10.3 红线）。
     *
     * @param menuId 页面菜单 id（服务端按请求路径反查得出）
     * @return 恰好一个 Boolean：当前用户（或 ADMIN）在该菜单上是否有授权行
     */
    public Mono<Boolean> isAuthorizedForCurrentUser(Long menuId) {
        return ReactiveSecurityUtils.getCurrentUser()
                .onErrorResume(AccessDeniedException.class, e -> Mono.empty())
                .flatMap(authUser -> isAuthorized(authUser, menuId))
                .defaultIfEmpty(false);
    }

    /**
     * 组合判定：{@link #isPageNode(Long)} {@code &&} {@link #isAuthorizedForCurrentUser(Long)}。
     * <p>短路顺序为先节点后授权：非页面节点直接 {@code false}，不再发起角色与授权行查询
     * （伪造坐标是攻击面，尽早失败也少一次回库）。
     *
     * @param menuId 页面菜单 id（服务端按请求路径反查得出）
     * @return 恰好一个 Boolean：该坐标是否可被当前用户使用
     */
    public Mono<Boolean> validate(Long menuId) {
        return isPageNode(menuId)
                .flatMap(pageNode -> pageNode
                        ? isAuthorizedForCurrentUser(menuId)
                        : Mono.just(false))
                .defaultIfEmpty(false)
                .doOnNext(valid -> {
                    if (valid) {
                        return;
                    }
                    if (menuId == null) {
                        // 该接口未登记在 sys_menu 按钮上、或归属不唯一（静态路由页与未登记接口）属正常输入，只记 debug，避免刷屏
                        log.debug("菜单归属校验未通过：menuId 缺失（该接口未登记在 sys_menu 按钮上，或归属不唯一）");
                    } else {
                        log.warn("菜单归属校验未通过：menuId={} 不是存活页面节点（menu_type≠2）或当前用户在其上无 permission_row 授权行",
                                menuId);
                    }
                });
    }

    /**
     * 授权判定内核（ADMIN 豁免在此，写法对齐 {@code doResolve} 首行）。
     */
    private Mono<Boolean> isAuthorized(AuthUser authUser, Long menuId) {
        List<String> roleCodes = authUser.getRoles();
        if (roleCodes != null && roleCodes.contains(ADMIN_ROLE_CODE)) {
            return Mono.just(true);
        }
        if (menuId == null || roleCodes == null || roleCodes.isEmpty()) {
            return Mono.just(false);
        }
        return Flux.fromIterable(roleCodes)
                .flatMap(sysRoleRepository::findByRoleCodeAndDeleteStatusFalse)
                .collectList()
                .flatMap(roles -> {
                    if (roles.isEmpty()) {
                        return Mono.just(false);
                    }
                    List<Long> roleIds = roles.stream().map(SysRoleEntity::getId).toList();
                    return permissionRowRepository
                            .findByRoleIdInAndMenuIdAndDeleteStatus(roleIds, menuId, false)
                            .hasElements()
                            .defaultIfEmpty(false);
                });
    }
}
