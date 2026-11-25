package com.ddd4j.domain.role.exception;

import com.ddd4j.domain.DomainException;
import com.ddd4j.domain.util.ErrorCode;

/**
 * 尝试删除或禁用最后一个 owner 角色，或移除所有 owner 角色下的启用用户时抛出。
 *
 * <h2>为什么错误码是 1207 而不是新码</h2>
 * 这一支的语义就是"你没有权限执行这个操作"，与既有的 {@code MENU_PERMISSION_DENIED(1207)} 同一件事；
 * 设计文档 F10 明确要求"无新码"。
 *
 * <h2>但文案必须说明原因</h2>
 * 只回 "Access denied"，用户看到的是"我点了删除但没删掉，为什么？"——黑话错误吞掉真实原因，
 * 正是 v2 D14 反对的那一类。所以本异常<b>复用 1207 的码、换一个文案键</b>
 * （{@code GlobalExceptionHandler} 取的是 {@code getMessageKey()} 与 {@code getArgs()}，不是 ErrorCode 的键）。
 */
public class LastOwnerProtectionException extends DomainException {

    private static final String MESSAGE_KEY = "error.role.lastOwner";

    public LastOwnerProtectionException() {
        super(ErrorCode.MENU_PERMISSION_DENIED);
    }

    @Override
    public String getMessageKey() {
        return MESSAGE_KEY;
    }
}
