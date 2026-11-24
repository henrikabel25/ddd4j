package com.ddd4j.domain.permissionColumn.exception;

import com.ddd4j.domain.DomainException;
import com.ddd4j.domain.util.ErrorCode;

/**
 * 动作不是 READ / CREATE / UPDATE 三值之一（v2 D2）。
 * <p>读、新建、更新三者<b>互不蕴含</b>：能读不代表能改，能改不代表能新建。动作写错就等于把规则挂到了
 * 另一件事上，生效点和预期完全不符，所以在入口就拒绝，不做"看不出来就当读"的猜测。
 */
public class PermissionColumnActionInvalidException extends DomainException {

    public PermissionColumnActionInvalidException(String action) {
        super(ErrorCode.PERMISSION_COLUMN_ACTION_INVALID, action);
    }
}
