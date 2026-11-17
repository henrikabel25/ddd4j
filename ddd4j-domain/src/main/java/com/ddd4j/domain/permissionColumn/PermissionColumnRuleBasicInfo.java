package com.ddd4j.domain.permissionColumn;

import com.ddd4j.domain.permissionColumn.exception.PermissionColumnEntityGroupInvalidException;
import com.ddd4j.domain.permissionColumn.exception.PermissionColumnFieldRuleKeyNullException;
import com.ddd4j.domain.permissionColumn.exception.PermissionColumnMenuIdNullException;
import com.ddd4j.domain.permissionColumn.exception.PermissionColumnSubjectDuplicateException;
import com.ddd4j.domain.permissionColumn.exception.PermissionColumnSubjectRequiredException;

import java.util.List;

/**
 * 列权限规则基本信息：<b>页面菜单(menu_type=2) × 实体组</b> + 四类授权主体（行内并集）+ 字段白名单。
 * <p>坐标随 D1/D18 由"按钮菜单"收敛为"页面 × 实体组"：{@code menuId} 的语义即<b>页面</b>节点 id，
 * {@code entityGroup} 是该页面内的实体边界（权限码前两段，如 {@code sys:user}、{@code gen:table}），
 * 白名单实际挂在 (页面, 组) 上，同一 (页面, 组) 多条规则取并集。
 *
 * <h3>不变量（紧凑构造器逐条把守，违反即抛自定义异常，文案走 i18n —— 契约 C-6）</h3>
 * <ol>
 *   <li>{@code menuId} 非空（节点类型必须为页面，那是需要查 {@code sys_menu} 的客观归属判定，
 *       由应用层 {@code PermissionColumnRuleCommandService} 用 {@code MenuScopeValidator.isPageNode} 把守，D3）；</li>
 *   <li>{@code entityGroup} 非空且形如"权限码前两段"（恰一个冒号、两段均非空）。
 *       <b>此条是防止列权限静默失效的关键</b>：该列 DDL 为 {@code NOT NULL DEFAULT ''}，
 *       空白组名会被运行期解析（{@code ColumnScopeResolver.buildPageCache}）当"未配组/孤儿组"忽略，
 *       规则存了却不生效、不报错；故值对象层面直接拒绝空白与畸形，不给它落库的机会；</li>
 *   <li>四个主体集合至少一个非空（不允许"无主体的规则"）；同维度内主体 id 不允许重复；</li>
 *   <li>字段白名单条目 {@code key} 非空白；空数组 = 命中主体无任何可见字段（与"无规则=全部可见"严格区分，D9/V4/V9）。
 *       白名单是否覆盖该组必填字段（D11）需要元数据，同属应用层校验，不在值对象里查库。</li>
 * </ol>
 * 组的比较一律精确相等（{@code gen:column} 与 {@code gen:columns} 是两个组，禁止 contains/前缀判断）。
 */
public record PermissionColumnRuleBasicInfo(Long menuId, String entityGroup, List<Long> roleIds, List<Long> deptIds,
                                            List<Long> postIds, List<Long> userIds,
                                            List<FieldRule> fieldRules) {

    /**
     * 实体组分隔符：组名 = 权限码前两段（D18），故合法组名恰含一个冒号且前后两段均非空。
     */
    private static final char GROUP_SEPARATOR = ':';

    public PermissionColumnRuleBasicInfo {
        if (menuId == null) {
            throw new PermissionColumnMenuIdNullException();
        }
        entityGroup = requireWellFormedGroup(entityGroup);
        roleIds = normalize(roleIds);
        deptIds = normalize(deptIds);
        postIds = normalize(postIds);
        userIds = normalize(userIds);
        if (roleIds.isEmpty() && deptIds.isEmpty() && postIds.isEmpty() && userIds.isEmpty()) {
            throw new PermissionColumnSubjectRequiredException();
        }
        fieldRules = fieldRules == null ? List.of() : List.copyOf(fieldRules);
    }

    private static List<Long> normalize(List<Long> ids) {
        List<Long> normalized = ids == null ? List.of() : List.copyOf(ids);
        if (normalized.stream().distinct().count() != normalized.size()) {
            throw new PermissionColumnSubjectDuplicateException();
        }
        return normalized;
    }

    /**
     * 组名规范化 + 形式校验（对外复用入口）：{@code saveByMenu} 定位 (页面,组) 桶、级联清理跳过畸形组遗留行
     * 都用它，口径与本记录不变量 2 完全一致，不留第二份判定。
     *
     * @param rawGroup 原始组名（允许 null/带空白）
     * @return trim 后的合法组名（形如 {@code sys:user}）
     * @throws com.ddd4j.domain.permissionColumn.exception.PermissionColumnEntityGroupInvalidException 空白或形式非法
     */
    public static String requireGroup(String rawGroup) {
        return requireWellFormedGroup(rawGroup);
    }

    private static String requireWellFormedGroup(String rawGroup) {
        if (rawGroup == null || rawGroup.isBlank()) {
            throw new PermissionColumnEntityGroupInvalidException(rawGroup);
        }
        String group = rawGroup.trim();
        int first = group.indexOf(GROUP_SEPARATOR);
        if (first <= 0 || first != group.lastIndexOf(GROUP_SEPARATOR) || first == group.length() - 1) {
            throw new PermissionColumnEntityGroupInvalidException(group);
        }
        return group;
    }

    /**
     * 字段白名单条目：key 为响应字段名，label 为展示名（空时默认同 key）。
     */
    public record FieldRule(String key, String label) {

        public FieldRule {
            if (key == null || key.isBlank()) {
                throw new PermissionColumnFieldRuleKeyNullException();
            }
            if (label == null || label.isBlank()) {
                label = key;
            }
        }
    }
}
