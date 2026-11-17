package com.ddd4j.domain.permissionColumn.exception;

import com.ddd4j.domain.DomainException;
import com.ddd4j.domain.util.ErrorCode;

/**
 * 列权限规则的挂载节点不是页面节点（D3 校验反转：旧口径"必须挂按钮"已作废，现在是"必须挂页面"）。
 * <p>目录（menu_type=1）与按钮（menu_type=3）一律拒绝；异常名与被删除的
 * {@code PermissionColumnMenuNotButtonException} 语义相反，不留两名并存（契约 C-6）。
 */
public class PermissionColumnMenuNotPageException extends DomainException {

    public PermissionColumnMenuNotPageException() {
        super(ErrorCode.PERMISSION_COLUMN_MENU_NOT_PAGE);
    }
}
