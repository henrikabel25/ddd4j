package com.ddd4j.application.service.permissionColumn;

import com.ddd4j.domain.menu.exception.MenuPermissionDeniedException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;

import java.util.LinkedHashSet;
import java.util.Set;

/**
 * 列级权限写路径守卫（各业务 CommandService 的统一接入点，D8/D10/D19）。
 *
 * <h2>口径</h2>
 * <ul>
 *   <li><b>update</b>：旧实体已 load、新命令 apply 之前，命令中白名单外字段用旧领域对象值回填
 *       （V4/V8，防"回显被剔除 → 提交清空"）；基本类型字段同样回填（D19），装不了 null 的字段
 *       绝不允许落到 java 默认值把已有数据清掉。</li>
 *   <li><b>create</b>：组装值对象之前，命令中白名单外字段忽略提交值（V9）——对象字段置 null，
 *       基本类型字段用类型零值覆盖（D19），与领域必填校验形成自然反馈。</li>
 *   <li><b>坐标只有 menuId + apiPath</b>（D8 已废除按钮后缀与 create→update→index 兜底链）：
 *       menuId 非法/缺失时本守卫<b>不再 no-op</b>，原样透传给 {@link ColumnScopeResolver#resolve(Long, String)}，
 *       由解析器按 D7 用 api 反查真实所属 (页面, 组)；反查不到 → {@code all=true} → 不剔不改（fail-open，D9）。</li>
 *   <li>ADMIN / 页面无规则 / 不命中任何规则 / 跨页共享接口 / 解析异常 → {@code all=true} → 不动命令。</li>
 * </ul>
 *
 * <h2>V9 空并集的写侧语义</h2>
 * 命中规则但白名单为空（一个字段都不给可见）时，读侧是"整行字段全隐"（V4），写侧必须等价于
 * <b>"整条命令不可改"</b>：只把全部字段回填成旧值再保存 = 静默放过（值没变、updateTime/审计却动了），
 * 因此 {@link #backfillForUpdate} 在"命令中没有任何一个白名单内<b>业务</b>字段"时直接抛
 * {@link MenuPermissionDeniedException}（i18n {@code error.menu.permission.denied} = Access denied，
 * 错误码 1207 是既有号段，本守卫只复用，不新增 ErrorCode、不动 i18n 文案）。
 * 判定用的白名单<b>先剔除结构字段</b>：结构字段恒可写（D6），"白名单只有 id/version"同样算整条不可改。
 * create 不拒绝：V9 原文要的就是"提交值被忽略、DB 为默认/null"，
 * 必填字段被清零/置 null 后由领域校验给出自然失败（D19）。
 * 另：{@code all=false} 而 {@code visibleFields==null} 属畸形解析值（缓存旧形态/脏数据），
 * 与读侧 {@link ColumnScopeJacksonSupport} 同口径 warn + fail-open 不动命令，不当空并集去拒绝。
 *
 * <h2>D6 结构字段</h2>
 * 解析阶段 {@code byGroup} 存的是<b>纯白名单</b>（结构字段并未并入，见 {@link ColumnScopeJacksonSupport} 只在读侧序列化时并入），
 * 所以写侧自己取 {@link FieldLockMetadata#STRUCT_FIELDS} 并入 update 的可见集：
 * update 时 {@code id}/{@code version}/{@code deleteStatus} 等被回填或剥掉，领域对象就组装不出来、乐观锁也会失配，
 * 故结构字段在 update 路径<b>始终可写</b>。create 路径<b>不</b>豁免：新建行不需要 id/version（由领域与数据库生成），
 * 把它们当白名单外字段忽略反而关闭了"隐藏字段却提交成功"的主键/软删标志改写口子，且与 V9 一致。
 * 实际配置里 {@code lockedFields = 结构 ∪ 必填} 已被配置台置灰必选（D11/D6），正常规则行必含结构字段，
 * 这里的并入只是对脏规则/手写规则的兜底。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ColumnScopeWriteGuard {

    private final ColumnScopeResolver columnScopeResolver;

    /**
     * update 接入点：解析当前用户在 (pageMenuId, apiPath) 下的可见字段，白名单外字段用 oldDomain 同名字段值回填命令。
     * menuId 非法/缺失不再直接返回——交给解析器的 D7 反查兜底；反查不到（{@code all=true}）才不动命令。
     *
     * @param menuId    页面菜单 id（服务端按请求路径反查得出，可为 null / 按钮 id，解析器负责兜底）
     * @param apiPath   本次写接口路径（组定位与 D7 反查用）
     * @param command   业务命令 DTO
     * @param oldDomain 已加载的旧领域对象（回填来源）
     */
    public Mono<Void> backfillForUpdate(Long menuId, String apiPath, Object command, Object oldDomain) {
        if (command == null || oldDomain == null) {
            return Mono.empty();
        }
        return columnScopeResolver.resolve(menuId, apiPath)
                .flatMap(result -> {
                    if (result.isAll()) {
                        return Mono.empty();
                    }
                    Set<String> whitelist = whitelist(result);
                    if (whitelist == null) {
                        log.warn("column scope update got malformed visibleFields=null with all=false, fail-open 不回填, apiPath={}", apiPath);
                        return Mono.empty();
                    }
                    if (!ColumnFieldIntrospector.hasWritableField(command, withoutStructFields(whitelist))) {
                        // V9：白名单为空 / 只剩结构字段 / 剩下的键本命令根本没有 = 整条命令不可改，
                        // 显式拒绝而不是把全部字段回填旧值后静默保存成功（updateTime/审计会白动一次）。
                        log.warn("column scope write denied: 命中规则但命令内无可改字段（白名单 {}），拒绝整条 update, apiPath={}",
                                whitelist, apiPath);
                        return Mono.error(new MenuPermissionDeniedException());
                    }
                    ColumnFieldIntrospector.backfill(command, oldDomain, withStructFields(whitelist));
                    return Mono.empty();
                })
                .then();
    }

    /**
     * create 接入点：解析当前用户在 (pageMenuId, apiPath) 下的可见字段，白名单外字段忽略提交值（D19）。
     * menuId 非法/缺失不再直接返回——交给解析器的 D7 反查兜底；反查不到（{@code all=true}）才不动命令。
     *
     * @param menuId  页面菜单 id（服务端按请求路径反查得出，可为 null / 按钮 id，解析器负责兜底）
     * @param apiPath 本次写接口路径（组定位与 D7 反查用）
     * @param command 业务命令 DTO
     */
    public Mono<Void> stripForCreate(Long menuId, String apiPath, Object command) {
        if (command == null) {
            return Mono.empty();
        }
        return columnScopeResolver.resolve(menuId, apiPath)
                .doOnNext(result -> {
                    if (result.isAll()) {
                        return;
                    }
                    Set<String> whitelist = whitelist(result);
                    if (whitelist == null) {
                        log.warn("column scope create got malformed visibleFields=null with all=false, fail-open 不动命令, apiPath={}", apiPath);
                        return;
                    }
                    ColumnFieldIntrospector.strip(command, whitelist);
                })
                .then();
    }

    /**
     * 解析结果里的<b>纯白名单</b>（{@code all=false} 时 visibleFields 即命中规则 field_rules 的 key 并集，可能为空）。
     * 原样返回，可能为 {@code null} —— 那是畸形值（{@code all=false} 却没有字段集合），
     * 由调用方按"与读侧 {@link ColumnScopeJacksonSupport} 同口径 fail-open"处理，绝不当成空并集去拒绝整条命令。
     */
    private static Set<String> whitelist(ColumnScopeResult result) {
        return result.getVisibleFields();
    }

    /**
     * update 的可见集 = 白名单 ∪ {@link FieldLockMetadata#STRUCT_FIELDS}（D6 写侧并入，读侧由 {@link ColumnScopeJacksonSupport} 出口统一负责）。
     */
    private static Set<String> withStructFields(Set<String> whitelist) {
        Set<String> writable = new LinkedHashSet<>(whitelist);
        writable.addAll(FieldLockMetadata.STRUCT_FIELDS);
        return writable;
    }

    /**
     * V9 判定用的白名单 = 白名单 − {@link FieldLockMetadata#STRUCT_FIELDS}：
     * 结构字段本来就恒可写（D6），它们勾得再多也不构成"这条命令有可改的业务字段"，
     * 否则"白名单只有 id/version"会退化成回填全部旧值后静默保存成功。
     */
    private static Set<String> withoutStructFields(Set<String> whitelist) {
        Set<String> business = new LinkedHashSet<>(whitelist);
        business.removeAll(FieldLockMetadata.STRUCT_FIELDS);
        return business;
    }
}
