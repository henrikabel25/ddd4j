package com.ddd4j.domain.permissionColumn.exception;

import com.ddd4j.domain.DomainException;
import com.ddd4j.domain.util.ErrorCode;

/**
 * 提交体缺少定位键（记录 id），无法确定要改哪一条（v1 #12 / D11）。
 * <p>既有实现里 {@code findById(null)} 会静默走到"保存成功"，用户以为改了、数据一行没动，
 * 这是本期必须堵掉的假成功；文案直接说"请带上被编辑记录的 id"，不报堆栈黑话（1978）。
 */
public class PermissionColumnKeyMissingException extends DomainException {

    public PermissionColumnKeyMissingException() {
        super(ErrorCode.PERMISSION_COLUMN_KEY_MISSING);
    }

    public PermissionColumnKeyMissingException(String commandType) {
        super(ErrorCode.PERMISSION_COLUMN_KEY_MISSING, commandType);
    }
}
