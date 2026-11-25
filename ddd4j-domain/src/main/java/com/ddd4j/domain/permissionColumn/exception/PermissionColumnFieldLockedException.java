package com.ddd4j.domain.permissionColumn.exception;

import com.ddd4j.domain.DomainException;
import com.ddd4j.domain.util.ErrorCode;

/**
 * 被列权限屏蔽的字段在提交时<b>带了与库里不同的值</b>（v2 D14′ 第三分支）。
 *
 * <h2>为什么错误码是 1207 而不是新码</h2>
 * 这一支的语义就是"你没这个字段的写权限"，与既有的 {@code MENU_PERMISSION_DENIED(1207)} 同一件事；
 * 本期号段 1972–1978 已在序号 1 定稿，不为它加码（F5 §5.2「复用 1207」）。
 *
 * <h2>但文案必须点名是哪个字段</h2>
 * 只回 "Access denied"，用户看到的是"我点了保存但没保存上，为什么？"——黑话错误吞掉真实原因，
 * 正是 v2 D14 反对的那一类。所以本异常<b>复用 1207 的码、换一个带 {@code {0}} 的文案键</b>
 * （{@code GlobalExceptionHandler} 取的是 {@code getMessageKey()} 与 {@code getArgs()}，不是 ErrorCode 的键）。
 */
public class PermissionColumnFieldLockedException extends DomainException {

    private static final String MESSAGE_KEY = "error.permissionColumn.fieldLocked";

    private final String field;

    public PermissionColumnFieldLockedException(String field) {
        super(ErrorCode.MENU_PERMISSION_DENIED, field);
        this.field = field;
    }

    public String getField() {
        return field;
    }

    @Override
    public String getMessageKey() {
        return MESSAGE_KEY;
    }
}
