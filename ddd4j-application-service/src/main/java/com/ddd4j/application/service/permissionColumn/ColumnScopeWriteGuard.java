package com.ddd4j.application.service.permissionColumn;

import com.ddd4j.domain.permissionColumn.ColumnRuleAction;
import com.ddd4j.domain.permissionColumn.exception.PermissionColumnKeyMissingException;
import com.ddd4j.domain.permissionColumn.exception.PermissionColumnFieldLockedException;
import com.ddd4j.domain.menu.exception.MenuPermissionDeniedException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * 列级权限写路径守卫（生效点②，各业务 CommandService 的统一接入点，F5 / D14′）。
 *
 * <h2>坐标：{@code (command 类全名, 动作)}，不再是 {@code (menuId, apiPath)}</h2>
 * 动作由<b>调用点自己声明</b>（{@link #guardCreate} 传 CREATE、{@link #guardUpdate} 传 UPDATE），
 * 因为同一份数据的读与写本来就是两条规则行，而写侧的类名在编译期就确定，
 * 不需要再靠请求路径反查页面（旧 D7 兜底链随 X-Menu-Id 一起废除）。
 *
 * <h2>黑名单语义（D5）</h2>
 * 解析器返回的是<b>屏蔽集</b>：集内字段看不见也改不了，集外字段一律正常。
 * 无规则 / ADMIN / 跨页共享 / 解析异常 → 屏蔽集为空 → 不动命令（fail-open，D9）。
 *
 * <h2>create（{@link #guardCreate}）</h2>
 * 先做 1975（字段必须是 owner 已在清单里确认过的，见 {@link ScanBaseline#requireConfirmed}），
 * 再把屏蔽集内字段<b>忽略提交值</b>（V9）：对象字段置 null、基本类型落类型零值（D19）。
 * create 不拒绝整条命令：新建行不需要 id/version，被清零的必填字段由领域校验给出自然失败。
 *
 * <h2>update 的三态（D14′）</h2>
 * 对每个被叉掉的字段，看命令里这个字段的<b>提交情况</b>：
 * <ol>
 *   <li><b>没带值</b>（对象字段 null；基本类型停在 java 零值）→ 用旧领域对象同名字段值<b>回填</b>后放行，
 *       不报错。这是"回显被剔除 → 整表单重新提交"的正常路径（V4/V8）。</li>
 *   <li><b>带了值且与旧值相同</b> → 放行（前端把不可见字段原值回传，不构成越权写入）。</li>
 *   <li><b>带了值且与旧值不同</b> → 抛 {@link PermissionColumnFieldLockedException}
 *       （错误码 1207 复用，文案键 {@code error.permissionColumn.fieldLocked} 走 i18n，
 *       报的是"字段名 + 无权修改"这种人话，不是 {@code field is not allowed}）。</li>
 * </ol>
 *
 * <h2>两道前置闸门</h2>
 * <ul>
 *   <li><b>1978 缺定位键</b>（{@link #requireUpdateKey}，调用点在 {@code repository.load(...)} <b>之前</b>）：
 *       命令有 {@code id} 字段却没提交值 → 直接拒。旧实现靠
 *       {@code findById(null)} 返回空 Mono 来"静默保存成功"，既绕过了三态判定又白刷 updateTime。</li>
 *   <li><b>V9 整条不可改</b>：屏蔽集盖住了命令里<b>全部</b>业务字段（结构字段除外）→
 *       {@link MenuPermissionDeniedException}，而不是"全部回填旧值后保存成功"的静默放过。</li>
 * </ul>
 *
 * <h2>D6 结构字段永不拦</h2>
 * {@code id}/{@code version}/{@code deleteStatus} 一类结构字段即便被误勾进屏蔽集也不参与三态拒绝，
 * 来源是扫描清单（{@link ScannedClass#structFields()}），不再是写死的 322 行常量表；
 * 清单扫不到（该 {@code commandType} 不在基线里）时退化为空集，此时仅靠 D14′ 自身判定，不猜。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ColumnScopeWriteGuard {

    private final ColumnScopeResolver columnScopeResolver;
    private final ScanBaseline scanBaseline;

    /**
     * create 接入点：1975 校验 + 屏蔽集内字段忽略提交值。
     *
     * @param commandType 命令 DTO 的 java 类（规则表的 {@code target_class}）
     * @param command     已绑定的命令对象
     */
    public Mono<Void> guardCreate(Class<?> commandType, Object command) {
        if (commandType == null || command == null) {
            return Mono.empty();
        }
        // fromRunnable 只发 onComplete、不发 onNext，所以这里必须 then()：写成 flatMap 会让整段忽略逻辑永不执行。
        return Mono.fromRunnable(() -> requireConfirmedFields(commandType, command))
                .then(Mono.defer(() -> columnScopeResolver.resolveWrite(commandType, ColumnRuleAction.CREATE)))
                .doOnNext(hidden -> {
                    if (!hidden.isEmpty()) {
                        ColumnFieldIntrospector.stripHidden(command, hidden);
                        log.debug("column scope create 忽略屏蔽字段提交值: {} {}", commandType.getSimpleName(), hidden);
                    }
                })
                .then();
    }

    /**
     * update 的前置闸门：<b>缺定位键 1978</b>，必须在 {@code repository.load(...)} <b>之前</b>调。
     * <p>放在 {@link #guardUpdate} 里面是没用的——旧实现在 {@code findById(null)} 上返回空 Mono，
     * {@code flatMap} 根本不执行，整条链静默走完 = "保存成功但一行没改"（v1 #12 要堵的就是这个假成功）。
     *
     * @param commandType 命令 DTO 的 java 类
     * @param command     已绑定的命令对象
     */
    public Mono<Void> requireUpdateKey(Class<?> commandType, Object command) {
        if (commandType == null || command == null) {
            return Mono.empty();
        }
        return Mono.fromRunnable(() -> requireLocatorKey(commandType, command)).then();
    }

    /**
     * update 接入点：1975 + D14′ 三态 + V9 整条拒绝。定位键判空是 {@link #requireUpdateKey}，
     * 因为那一关必须赶在 load 之前，本方法已经在 load 之后了。
     *
     * @param commandType 命令 DTO 的 java 类
     * @param command     已绑定的命令对象
     * @param oldDomain   已加载的旧领域对象（三态比对与回填的来源）；为 null 时无从比对，按 fail-open 不动命令
     */
    public Mono<Void> guardUpdate(Class<?> commandType, Object command, Object oldDomain) {
        if (commandType == null || command == null) {
            return Mono.empty();
        }
        // defer：1975/1978 是抛异常式闸门，不套 defer 就会在装配阶段直接抛给调用方，
        // 业务链拿不到 onError（CommandService 里 guardUpdate 是在 flatMap 内被调用的）。
        return Mono.defer(() -> guardUpdateNow(commandType, command, oldDomain));
    }

    private Mono<Void> guardUpdateNow(Class<?> commandType, Object command, Object oldDomain) {
        requireConfirmedFields(commandType, command);
        if (oldDomain == null) {
            log.warn("column scope update 没有旧领域对象可比对（oldDomain=null），跳过三态, commandType={}",
                    commandType.getSimpleName());
            return Mono.empty();
        }
        Set<String> struct = structFields(commandType);
        return columnScopeResolver.resolveWrite(commandType, ColumnRuleAction.UPDATE)
                .flatMap(hidden -> {
                    if (hidden.isEmpty()) {
                        return Mono.empty();
                    }
                    Set<String> guarded = withoutStructFields(struct, hidden);
                    if (!hasWritableBusinessField(command, struct, guarded)) {
                        // 命令里业务字段全被叉（结构字段不参与判定）= 整条不可改，
                        // V9 要显式拒绝，而不是"全部回填旧值后保存成功"那种刷脏 updateTime 的静默放过。
                        log.warn("column scope write denied: 命令内业务字段全在屏蔽集（{}），拒绝整条 update, commandType={}",
                                hidden, commandType.getSimpleName());
                        return Mono.error(new MenuPermissionDeniedException());
                    }
                    for (String field : guarded) {
                        Mono<Void> verdict = judgeField(commandType, command, oldDomain, field);
                        if (verdict != null) {
                            return verdict;
                        }
                    }
                    return Mono.empty();
                })
                .then();
    }

    /**
     * 单个屏蔽字段的三态判定。返回 {@code null} 表示"这个字段放行，继续看下一个"
     * （分支①回填完、分支②同值、以及该字段在本命令里根本没有值）；返回 Mono 表示已得出结论。
     */
    private Mono<Void> judgeField(Class<?> commandType, Object command, Object oldDomain, String field) {
        Class<?> fieldType = ColumnFieldIntrospector.fieldType(command, field);
        if (fieldType == null) {
            return null;
        }
        Object submitted = ColumnFieldIntrospector.readValue(command, field);
        if (submitted == ColumnFieldIntrospector.ABSENT) {
            return null;
        }
        if (ColumnFieldIntrospector.isUnsubmitted(submitted, fieldType)) {
            ColumnFieldIntrospector.backfillOne(command, oldDomain, field);
            log.debug("column scope update 分支①（未提交）回填旧值: {}#{}", commandType.getSimpleName(), field);
            return null;
        }
        Object oldValue = ColumnFieldIntrospector.oldValue(oldDomain, field, fieldType);
        if (oldValue != ColumnFieldIntrospector.ABSENT
                && Objects.equals(ColumnFieldIntrospector.canonical(submitted), ColumnFieldIntrospector.canonical(oldValue))) {
            log.debug("column scope update 分支②（同值）放行: {}#{}", commandType.getSimpleName(), field);
            return null;
        }
        log.warn("column scope write denied: 字段 {}#{} 被叉且提交值与旧值不同，拒绝, submitted={}, old={}",
                commandType.getSimpleName(), field, ColumnFieldIntrospector.canonical(submitted),
                oldValue == ColumnFieldIntrospector.ABSENT ? "<无同名旧字段>" : ColumnFieldIntrospector.canonical(oldValue));
        return Mono.error(new PermissionColumnFieldLockedException(field));
    }

    /**
     * 1978：命令类声明了 {@code id} 字段却没带定位键 —— 更新定位不到行，旧实现会在
     * {@code findById(null)} 上空跑（既不报错也不改数据），这里显式拒绝。
     * 类上没有 {@code id} 字段（按业务键更新的命令）直接跳过，不猜。
     */
    private static void requireLocatorKey(Class<?> commandType, Object command) {
        Object id = ColumnFieldIntrospector.readValue(command, "id");
        if (id == ColumnFieldIntrospector.ABSENT) {
            return;
        }
        boolean missing = id == null || (id instanceof CharSequence text && text.toString().isBlank());
        if (missing) {
            throw new PermissionColumnKeyMissingException(commandType == null ? null : commandType.getSimpleName());
        }
    }

    /**
     * 1975：命令里<b>真正带了提交值</b>的字段必须在扫描清单里存在（代码新增字段 owner 尚未确认 → 谁都不能写）。
     * 只看"有值"的字段，避免"屏蔽字段没填 → 回填旧值"的正常路径被 1975 抢着报（D14′ 分支①优先）。
     */
    private void requireConfirmedFields(Class<?> commandType, Object command) {
        List<String> names = ColumnFieldIntrospector.businessFieldNames(command);
        for (String name : names) {
            Class<?> fieldType = ColumnFieldIntrospector.fieldType(command, name);
            Object value = ColumnFieldIntrospector.readValue(command, name);
            if (value == ColumnFieldIntrospector.ABSENT
                    || ColumnFieldIntrospector.isUnsubmitted(value, fieldType)) {
                continue;
            }
            scanBaseline.requireConfirmed(commandType, name);
        }
    }

    /**
     * V9 判定（黑名单版）：命令里是否还有<b>至少一个</b>既不是结构字段、也没被叉掉的业务字段。
     * 只看结构字段（{@code id} 一类）不算数——它们恒可写（D6），勾掉全部业务字段却留着 id 同样是一条改不了任何东西的命令。
     */
    private static boolean hasWritableBusinessField(Object command, Set<String> struct, Set<String> hidden) {
        for (String name : ColumnFieldIntrospector.businessFieldNames(command)) {
            if (!struct.contains(name) && !hidden.contains(name)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 三态判定用的屏蔽集 = 屏蔽集 − 结构字段（D6：结构字段被回填或剥掉会让领域对象组装不出来、
     * 乐观锁失配，所以永不参与"提交值异于旧值 → 拒绝"）。
     */
    private static Set<String> withoutStructFields(Set<String> struct, Set<String> hidden) {
        Set<String> guarded = new LinkedHashSet<>(hidden);
        guarded.removeAll(struct);
        return guarded;
    }

    /**
     * 结构字段来源＝F2 扫描清单（{@link ScannedClass#structFields()}）。扫不到该类时是空集：
     * 宁可不豁免结构字段，也不按名字猜（猜错会把 {@code id} 判成"提交值与旧值不同"而误拒）。
     */
    private Set<String> structFields(Class<?> commandType) {
        return scanBaseline.scanned(commandType).map(ScannedClass::structFields).orElse(Set.of());
    }
}
