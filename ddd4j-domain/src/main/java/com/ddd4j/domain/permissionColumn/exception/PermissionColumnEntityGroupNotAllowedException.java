package com.ddd4j.domain.permissionColumn.exception;

import com.ddd4j.domain.DomainException;
import com.ddd4j.domain.util.ErrorCode;

import java.util.Collection;
import java.util.stream.Collectors;

/**
 * 规则要挂载的实体组不属于该页面（D3 新增校验，V30：手写脏组/权限码漂移后的倒挂组一律拒绝保存）。
 * <p>合法组集合由 {@code EntityGroupResolver.entityGroups(pageId)} 现算（权限码前两段派生，无组名字典表），
 * 错误信息把它原样列出，管理员据此改正，不必再去猜页面里有哪些实体。
 * <p>比较口径：精确相等（{@code gen:column} 与 {@code gen:columns} 是两个不同组，禁止 contains/前缀判断）。
 */
public class PermissionColumnEntityGroupNotAllowedException extends DomainException {

    public PermissionColumnEntityGroupNotAllowedException(String entityGroup, Collection<String> allowedGroups) {
        super(ErrorCode.PERMISSION_COLUMN_ENTITY_GROUP_NOT_ALLOWED, entityGroup, join(allowedGroups));
    }

    private static String join(Collection<String> allowedGroups) {
        if (allowedGroups == null || allowedGroups.isEmpty()) {
            return "（该页当前无实体组）";
        }
        return allowedGroups.stream().sorted().collect(Collectors.joining(", ", "[", "]"));
    }
}
