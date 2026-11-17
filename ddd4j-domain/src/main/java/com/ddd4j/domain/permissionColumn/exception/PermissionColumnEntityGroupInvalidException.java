package com.ddd4j.domain.permissionColumn.exception;

import com.ddd4j.domain.DomainException;
import com.ddd4j.domain.util.ErrorCode;

/**
 * 实体组名为空白或形式非法（不是"权限码前两段"形式，如空串、{@code sys:user:list}、{@code sys:}）。
 * <p>为什么值对象必须拒绝它：{@code permission_column.entity_group} 是 {@code NOT NULL DEFAULT ''}，
 * 一旦空白组名落库，运行期解析会把它当"未配组/孤儿组"直接忽略（{@code ColumnScopeResolver.buildPageCache}），
 * 结果是<b>规则存了但完全不生效、不报错、不剔列</b>。在值对象层拒绝就没机会造出这种行。
 */
public class PermissionColumnEntityGroupInvalidException extends DomainException {

    public PermissionColumnEntityGroupInvalidException(String entityGroup) {
        super(ErrorCode.PERMISSION_COLUMN_ENTITY_GROUP_INVALID, entityGroup);
    }
}
