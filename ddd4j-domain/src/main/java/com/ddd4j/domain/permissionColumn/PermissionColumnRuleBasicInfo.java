package com.ddd4j.domain.permissionColumn;

import com.ddd4j.domain.permissionColumn.exception.PermissionColumnSubjectDuplicateException;
import com.ddd4j.domain.permissionColumn.exception.PermissionColumnSubjectRequiredException;
import com.ddd4j.domain.permissionColumn.exception.PermissionColumnTargetClassInvalidException;

import java.util.Comparator;
import java.util.List;

/**
 * 列权限规则基本信息（v2 D1、D23）：<b>哪份数据（{@link ColumnRuleCoordinate#targetClass()}）
 * × 哪个动作（{@link ColumnRuleAction}）</b> + 五类授权主体（行内取并集）+ 屏蔽字段黑名单。
 * <p>坐标随 D1/D18 由"页面菜单 × 实体组"换成"数据类 × 动作"：同一份数据的读、新建、更新是三条互不蕴含的规则，
 * 各自独立保存（用户原话：index、create、update 之间独立）。
 *
 * <h3>不变量（紧凑构造器逐条把守，违反即抛自定义异常，文案走 i18n —— 契约 C-6）</h3>
 * <ol>
 *   <li>{@code coordinate} 非空，类名形式合法（1972）、动作在三值内（1973）；
 *       "类名在不在扫描清单里"要那份清单做输入，由应用层调
 *       {@link ColumnRuleCoordinate#requireKnownIn(java.util.Set)} 把守，值对象不查库；</li>
 *   <li>五个主体集合至少一个非空（不允许"无主体的规则"）；同维度内 id 不允许重复，
 *       存进去的 id 统一升序 —— 主体集合相同即同一组，提交顺序不该让规则看起来变了；</li>
 *   <li>{@code excludedFields} 挂的类必须就是坐标那个类，字段名形式合法（1974）。
 *       <b>黑名单语义（D2/D20）：清单里的字段=不能看/不能改，空清单=一个都不叉=全部可见</b>，
 *       与老白名单"空数组=无任何可见字段"正好相反，读注释与判据都按新口径。</li>
 * </ol>
 * 数据类名、字段名的比较一律精确相等（{@code SysUserView} 与 {@code SysUserPostView} 是两份数据），禁止前缀与模糊匹配。
 */
public record PermissionColumnRuleBasicInfo(ColumnRuleCoordinate coordinate,
                                           List<Long> roleIds, List<Long> deptIds, List<Long> deptTreeIds,
                                           List<Long> postIds, List<Long> userIds,
                                           ExcludedColumnFields excludedFields) {

    public PermissionColumnRuleBasicInfo {
        if (coordinate == null) {
            throw new PermissionColumnTargetClassInvalidException(null);
        }
        roleIds = normalize(roleIds);
        deptIds = normalize(deptIds);
        deptTreeIds = normalize(deptTreeIds);
        postIds = normalize(postIds);
        userIds = normalize(userIds);
        if (roleIds.isEmpty() && deptIds.isEmpty() && deptTreeIds.isEmpty()
                && postIds.isEmpty() && userIds.isEmpty()) {
            throw new PermissionColumnSubjectRequiredException();
        }
        if (excludedFields == null) {
            excludedFields = coordinate.excludedFields(List.of());
        } else if (!coordinate.targetClass().equals(excludedFields.targetClass())) {
            throw new PermissionColumnTargetClassInvalidException(excludedFields.targetClass());
        }
    }

    /**
     * 字符串入口（命令 DTO、仓储读回来的都是字符串）：动作按三值解析、类名按形式校验、屏蔽字段按形式校验，
     * 三段把关分别落 1973 / 1972 / 1974，本类不再重复写一份判定。
     */
    public static PermissionColumnRuleBasicInfo of(String targetClass, String rawAction,
                                                   List<Long> roleIds, List<Long> deptIds, List<Long> deptTreeIds,
                                                   List<Long> postIds, List<Long> userIds,
                                                   List<String> excludedFields) {
        ColumnRuleCoordinate coordinate = ColumnRuleCoordinate.of(targetClass, rawAction);
        return new PermissionColumnRuleBasicInfo(coordinate, roleIds, deptIds, deptTreeIds, postIds, userIds,
                coordinate.excludedFields(excludedFields));
    }

    public String targetClass() {
        return coordinate.targetClass();
    }

    public ColumnRuleAction action() {
        return coordinate.action();
    }

    /**
     * 屏蔽掉的字段名（黑名单内容），空表 = 该 (数据类, 动作) 下没有屏蔽任何字段。
     */
    public List<String> excludedFieldNames() {
        return excludedFields.fields();
    }

    /**
     * <b>主体组指纹</b>：坐标契约 C-1 的第三段 {@code (target_class, action, 主体组)} 里"主体组"的表示。
     * 五个维度的 id 取并集意义下的集合（已升序），用维度名前缀隔开，故
     * 「角色 1 + 用户 9」与「角色 1 + 部门 9」是两个不同的组，且同一组成员不论提交顺序指纹都相同。
     * <p>它同时是配置台"保存本组"的定位键与版本戳口径（03-UI稿 :151、:153）：
     * 一次提交替换的就是 (数据类, 动作, 本指纹) 这一组规则行。
     */
    public String subjectKey() {
        return subjectKeyOf(roleIds, deptIds, deptTreeIds, postIds, userIds);
    }

    /**
     * 指纹的对外复用入口：仓储/读模型拿规则行算指纹时必须走这里，不留第二份拼法。
     */
    public static String subjectKeyOf(List<Long> roleIds, List<Long> deptIds, List<Long> deptTreeIds,
                                      List<Long> postIds, List<Long> userIds) {
        return "role:" + joined(roleIds)
                + "|dept:" + joined(deptIds)
                + "|deptTree:" + joined(deptTreeIds)
                + "|post:" + joined(postIds)
                + "|user:" + joined(userIds);
    }

    private static String joined(List<Long> ids) {
        return ids == null ? "" : ids.stream().sorted().map(String::valueOf).reduce((a, b) -> a + "," + b).orElse("");
    }

    private static List<Long> normalize(List<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }
        List<Long> sorted = ids.stream().sorted(Comparator.nullsFirst(Comparator.naturalOrder())).toList();
        if (sorted.stream().distinct().toList().size() != ids.size()) {
            throw new PermissionColumnSubjectDuplicateException();
        }
        return sorted;
    }
}
