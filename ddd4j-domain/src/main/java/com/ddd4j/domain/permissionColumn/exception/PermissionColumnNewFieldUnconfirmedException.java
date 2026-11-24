package com.ddd4j.domain.permissionColumn.exception;

import com.ddd4j.domain.DomainException;
import com.ddd4j.domain.util.ErrorCode;

/**
 * 提交的字段是数据类上新增的、owner 还没在列权限页确认过（v2 D4 写侧 / v1 #14）。
 * <p>黑名单语义下"没配过 = 全可见"，如果新字段也照这个口径放开，改代码的人就能靠加字段
 * 绕过列权限（提权面）。所以新增字段默认<b>谁都不能提交</b>，直到 owner 在配置台点一次确认。
 * 文案里点名"由 owner 在列权限页确认"，只说"字段不允许"是黑话（1975）。
 */
public class PermissionColumnNewFieldUnconfirmedException extends DomainException {

    public PermissionColumnNewFieldUnconfirmedException(String field, String targetClass) {
        super(ErrorCode.PERMISSION_COLUMN_NEW_FIELD_UNCONFIRMED, field, targetClass);
    }
}
