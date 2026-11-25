package com.ddd4j.application.service.permissionColumn;

import com.ddd4j.domain.permissionColumn.exception.PermissionColumnCriteriaLockedException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/**
 * 列权限条件侧守卫（生效点③，F4 / v1 #7 / 验收 A3）。
 *
 * <h2>为什么序列化层挡不住这一处</h2>
 * F3 的序列化层只管<b>响应里</b>不出现被屏蔽字段。查询条件是<b>入参</b>，响应剔除碰不到它：
 * 只要 {@code phone} 还能当 {@code WHERE} 条件用，被屏蔽的号码就照样能被二分试出来
 * （改成一页 1 条、挨个尾号试，返回值全是 null，但"有没有命中"本身就是答案）。
 * 所以 v1 第 5 节单独定了一处生效：<b>被屏蔽字段不许当条件、不许当排序，违规请求明确报错</b>；
 * 验收 A3 要的正是"报错"而不是"空列表"。
 *
 * <h2>坐标与写侧同源：{@code (view 类全名, READ)}</h2>
 * 由<b>调用点自己声明</b>是哪份数据（{@code SysUserView.class}），与 F5 的
 * {@code (command 类全名, CREATE/UPDATE)} 一个路子，不靠请求路径反查页面。
 * 屏蔽集取 {@link ColumnScopeResolver#resolveRead(Set)} 那份（与序列化层同一个缓存键
 * {@code col:scope:{userId}:{类名}:READ}，不会多打一次库）。
 *
 * <h2>只拦"真的当条件提交了"的字段</h2>
 * 前端搜索框通常是整个 query DTO 一起发过来，没填的字段是 null / 空串。
 * 若按"字段出现在 DTO 里"就拒，受限账号连正常搜索都发不出去（空条件也被当成越权）。
 * 所以 {@link #conditions} 收的是<b>字段名 + 提交值</b>成对，值为 null / 空白串 / 空集合的按"没提交"放过
 * ——这与 F5 写侧 D14′ 分支①"没带值就不算试图写"是同一个判据。
 *
 * <h2>fail-open（C-3）</h2>
 * 类不在扫描清单、规则解析异常、ADMIN、未登录 → 屏蔽集为空 → 条件原样放行。
 * 列权限算不出来的后果必须是"这次没拦住"，不能是"业务列表接口 500"。
 *
 * <h2>D6 结构字段永不拦</h2>
 * {@code id}/{@code version}/{@code deleteStatus} 一类即便被误勾进屏蔽集也不拒条件
 * ——列表接口恒按 {@code deleteStatus} 过滤，拦它等于把所有账号的列表打成空。
 * 来源同样是扫描清单（{@link ScannedClass#structFields()}），扫不到就退化成空集，不猜。
 *
 * <h2>排序：本轮没有可接的调用点</h2>
 * v1 那句"不许当排序"要写代码得有个<b>用户可控的排序入口</b>。实测全仓
 * {@code *QueryService} 里构造 {@code Sort} 的只有 {@code SysMenuQueryService} 三处
 * {@code Sort.by("sort_order")}，全是硬编码；所有 {@code *PageQuery}/{@code *Query} DTO
 * 里没有任何 {@code sort}/{@code orderField}/{@code asc} 字段，也没有一处 {@code Pageable}。
 * 因此本类<b>不提供 {@code rejectSort}</b>：没有调用点的方法就是死代码。
 * 等前端真的把排序传上来（本期不做）再加，加的位置就是这个类多一个方法、各调用点多传一个参数。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ColumnCriteriaGuard {

    private final ColumnScopeResolver columnScopeResolver;

    private final ScanBaseline scanBaseline;

    /**
     * 拼条件前的闸门：{@code nameValuePairs} 是<b>字段名与提交值交替</b>的成对入参，
     * 例如 {@code conditions("username", query.getUsername(), "phone", query.getPhone())}。
     * <p>字段名用 java 字段名（与 {@code field_rules} / 屏蔽集的键同源），不是数据库列名。
     */
    public static Map<String, Object> conditions(Object... nameValuePairs) {
        Map<String, Object> conditions = new LinkedHashMap<>();
        if (nameValuePairs == null) {
            return conditions;
        }
        if (nameValuePairs.length % 2 != 0) {
            // 调用点写漏一个值（少传/多传）是编码错误，不是用户输入：按空条件放行，别把业务接口打死。
            log.warn("column criteria conditions 参数不是成对的，按空条件处理: length={}", nameValuePairs.length);
            return conditions;
        }
        for (int i = 0; i + 1 < nameValuePairs.length; i += 2) {
            if (nameValuePairs[i] instanceof String name && !name.isBlank()) {
                conditions.put(name, nameValuePairs[i + 1]);
            }
        }
        return conditions;
    }

    /**
     * 任一<b>真正提交了值</b>的条件字段落在该数据类本次的屏蔽集里 → {@link PermissionColumnCriteriaLockedException}
     * （复用 1207，文案点名是哪个字段）。
     *
     * @param viewClass  这一页数据对应的 view 类（规则表的 {@code target_class}）
     * @param conditions {@link #conditions} 组装的"字段名 → 提交值"
     */
    public Mono<Void> rejectIfHidden(Class<?> viewClass, Map<String, Object> conditions) {
        if (viewClass == null || conditions == null || conditions.isEmpty()) {
            return Mono.empty();
        }
        Set<String> submitted = submittedFieldNames(conditions);
        if (submitted.isEmpty()) {
            return Mono.empty();
        }
        Set<String> struct = scanBaseline.scanned(viewClass).map(ScannedClass::structFields).orElse(Set.of());
        return columnScopeResolver.resolveRead(Set.of(viewClass.getName()))
                .flatMap(scope -> {
                    if (scope.isEmpty()) {
                        return Mono.empty();
                    }
                    for (String field : submitted) {
                        if (!struct.contains(field) && scope.isHidden(viewClass, field)) {
                            log.warn("column criteria denied: 字段 {}#{} 被屏蔽却当了查询条件, value={}",
                                    viewClass.getSimpleName(), field, conditions.get(field));
                            return Mono.error(new PermissionColumnCriteriaLockedException(field));
                        }
                    }
                    return Mono.empty();
                })
                .then();
    }

    /**
     * "没提交"的判据：null、空白串、空集合 / 空数组。基本类型的 0 在这里<b>算提交值</b>
     * （搜索框里的 0 是用户真填的，不像命令对象那样和"没赋值"撞车）。
     */
    private static Set<String> submittedFieldNames(Map<String, Object> conditions) {
        Set<String> names = new LinkedHashSet<>();
        conditions.forEach((name, value) -> {
            if (!isUnsubmitted(value)) {
                names.add(name);
            }
        });
        return names;
    }

    private static boolean isUnsubmitted(Object value) {
        if (value == null) {
            return true;
        }
        if (value instanceof CharSequence text) {
            return text.toString().isBlank();
        }
        if (value instanceof Collection<?> collection) {
            return collection.isEmpty();
        }
        if (value instanceof Map<?, ?> map) {
            return map.isEmpty();
        }
        return value instanceof Object[] array && array.length == 0;
    }
}
