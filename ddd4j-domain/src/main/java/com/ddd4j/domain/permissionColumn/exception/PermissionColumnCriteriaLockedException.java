package com.ddd4j.domain.permissionColumn.exception;

import com.ddd4j.domain.DomainException;
import com.ddd4j.domain.util.ErrorCode;

/**
 * 被列权限屏蔽的字段被当成<b>查询条件</b>提交上来（四处生效之 ③，F4 / v1 #7 / 验收 A3）。
 *
 * <h2>为什么不能静默丢掉这个条件</h2>
 * 屏蔽的语义是"这个字段你看不见"。把它当条件还能用，就等于给了一个<b>探测</b>通道：
 * 挨个试 {@code phone=13800000001..} 就能把号码从只有 4 位的尾号里试出来。
 * 所以 v1 第 5 节定的是"不许当条件、不许当排序，违规请求<b>明确报错</b>"，
 * 验收 A3 要的就是"报错"而不是"空列表"——空列表会让调用方以为"确实没这条数据"。
 *
 * <h2>错误码复用 1207</h2>
 * 与 {@link PermissionColumnFieldLockedException} 同一口径：语义都是"这个字段你没权限"，
 * 本期号段 1972–1978 已定稿不再加码（F4 §4.5「无错误码新增」）；文案键单独换一个带
 * {@code {0}} 的，好让前端能报出<b>是哪个字段</b>不能当条件。
 */
public class PermissionColumnCriteriaLockedException extends DomainException {

    private static final String MESSAGE_KEY = "error.permissionColumn.criteriaFieldLocked";

    private final String field;

    public PermissionColumnCriteriaLockedException(String field) {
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
