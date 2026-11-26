package com.ddd4j.domain.permissionRow.exception;

import com.ddd4j.domain.DomainException;
import com.ddd4j.domain.util.ErrorCode;

/**
 * 保存的行范围指向的数据类不在代码扫描出的清单里，或指向的是写侧 Command 类（1977）。
 * <p>行范围运行期按类名精确匹配（{@code RowScopeResolver.resolve} 的 targetClass 就是调用方传入的
 * {@code XxxView.class.getCanonicalName()}）：类名写错、写成已改名的旧类、写成 Command 类，
 * 范围都会<b>静默不生效</b>——列表要么全空要么全放开，没人看得出来。所以判据必须落在保存前。
 */
public class PermissionScopeTargetClassInvalidException extends DomainException {

    public PermissionScopeTargetClassInvalidException(String targetClass) {
        super(ErrorCode.PERMISSION_SCOPE_TARGET_CLASS_INVALID, targetClass);
    }
}
