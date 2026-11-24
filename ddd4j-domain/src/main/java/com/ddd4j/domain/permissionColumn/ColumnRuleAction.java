package com.ddd4j.domain.permissionColumn;

import com.ddd4j.domain.permissionColumn.exception.PermissionColumnActionInvalidException;

/**
 * 列权限的动作维度（v2 D2）：读、新建、更新三值，<b>互不蕴含</b>。
 * <p>库里存的就是这三个字面值（{@code permission_column.action}），大小写不敏感地进来、统一成大写存出去。
 */
public enum ColumnRuleAction {

    READ,
    CREATE,
    UPDATE;

    /**
     * 解析外部传入的动作字符串（前端提交、命令参数都走这里）。
     *
     * @param raw 原始动作，允许带空白、允许小写
     * @return 对应枚举
     * @throws PermissionColumnActionInvalidException 空白或不在三值内（1973）
     */
    public static ColumnRuleAction from(String raw) {
        if (raw != null) {
            String trimmed = raw.trim();
            for (ColumnRuleAction action : values()) {
                if (action.name().equalsIgnoreCase(trimmed)) {
                    return action;
                }
            }
        }
        throw new PermissionColumnActionInvalidException(raw);
    }
}
