package com.ddd4j.domain.permissionColumn;

import com.ddd4j.domain.permissionColumn.exception.PermissionColumnActionInvalidException;
import com.ddd4j.domain.permissionColumn.exception.PermissionColumnTargetClassInvalidException;

import java.util.List;
import java.util.Set;

/**
 * 列权限规则的坐标（v2 D1、D23）：<b>哪份数据（数据类全限定名）+ 哪个动作（读/新建/更新）</b>。
 * <p>本期它取代"页面菜单 id + 实体组"成为规则挂靠点，运行期三处生效点（响应序列化、命令参数绑定、
 * 拼查询条件）都按这个坐标精确取规则，因此类名的形式在这里就把它守住：
 * 空白、含空格、写成 {@code List<Foo>} 或 {@code Foo[]} 这类"不是类名"的值一律拒绝（1972）。
 * <p>"类名在不在扫描清单里"需要清单这一份输入，由 {@link #requireKnownIn(Set)} 承担，
 * 调用方把清单（内存里的那份扫描产物）传进来即可，<b>不需要数据库配合</b>。
 */
public record ColumnRuleCoordinate(String targetClass, ColumnRuleAction action) {

    public ColumnRuleCoordinate {
        targetClass = requireClassName(targetClass);
        if (action == null) {
            throw new PermissionColumnActionInvalidException(null);
        }
    }

    /**
     * 字符串入口：动作按三值解析（非法即 1973），类名按形式校验（非法即 1972）。
     */
    public static ColumnRuleCoordinate of(String targetClass, String rawAction) {
        return new ColumnRuleCoordinate(targetClass, ColumnRuleAction.from(rawAction));
    }

    /**
     * 校验类名确实在扫描出的数据类清单里（1972）。清单是内存产物，故本方法不碰数据库。
     *
     * @param knownClasses 扫描产物里的数据类全限定名集合
     */
    public ColumnRuleCoordinate requireKnownIn(Set<String> knownClasses) {
        if (knownClasses == null || !knownClasses.contains(targetClass)) {
            throw new PermissionColumnTargetClassInvalidException(targetClass);
        }
        return this;
    }

    /**
     * 带同类屏蔽字段清单的构造入口，形式校验只做一次。
     */
    public ExcludedColumnFields excludedFields(List<String> fields) {
        return new ExcludedColumnFields(targetClass, fields);
    }

    /**
     * 类名形式校验（对外复用入口，1972）：配置台入参、级联清理跳过畸形行都要它，判定与构造器逐字同一份。
     *
     * @param rawClassName 原始类名（允许 null/带空白）
     * @return trim 后的类名
     * @throws com.ddd4j.domain.permissionColumn.exception.PermissionColumnTargetClassInvalidException 空白、含空格、写成 {@code List<Foo>}/{@code Foo[]}
     */
    public static String requireClassName(String rawClassName) {
        if (rawClassName == null || rawClassName.isBlank()) {
            throw new PermissionColumnTargetClassInvalidException(rawClassName);
        }
        String className = rawClassName.trim();
        if (className.chars().anyMatch(Character::isWhitespace)
                || className.indexOf('<') >= 0 || className.indexOf('[') >= 0) {
            throw new PermissionColumnTargetClassInvalidException(className);
        }
        return className;
    }
}
