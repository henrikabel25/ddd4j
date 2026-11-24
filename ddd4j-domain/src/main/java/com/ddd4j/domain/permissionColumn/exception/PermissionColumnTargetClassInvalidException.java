package com.ddd4j.domain.permissionColumn.exception;

import com.ddd4j.domain.DomainException;
import com.ddd4j.domain.util.ErrorCode;

/**
 * 保存的类名不在代码扫描出的数据类清单里（v2 D23）。
 * <p>坐标从"菜单"换成"数据类"以后，类名就是规则的主键的一部分：写错、写野、写成一个已改名的旧类，
 * 规则都会<b>静默不生效</b>（运行期按类名精确匹配）。所以清单判据必须在保存前挡住，不留坏行。
 */
public class PermissionColumnTargetClassInvalidException extends DomainException {

    public PermissionColumnTargetClassInvalidException(String targetClass) {
        super(ErrorCode.PERMISSION_COLUMN_TARGET_CLASS_INVALID, targetClass);
    }
}
