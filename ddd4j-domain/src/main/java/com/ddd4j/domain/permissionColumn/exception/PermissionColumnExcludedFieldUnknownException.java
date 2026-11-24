package com.ddd4j.domain.permissionColumn.exception;

import com.ddd4j.domain.DomainException;
import com.ddd4j.domain.util.ErrorCode;

/**
 * 屏蔽字段名为空白，或不属于该数据类（v2 D3 黑名单语义）。
 * <p>黑名单按"类名 + 字段名"精确匹配生效，写错的字段名<b>不会报错也不会生效</b>：
 * 配置的人以为屏蔽了，实际那个字段照旧可见。空白元素还会让"这组到底屏蔽了什么"变得无法解释，
 * 所以两者一起在值对象层拒绝。
 */
public class PermissionColumnExcludedFieldUnknownException extends DomainException {

    public PermissionColumnExcludedFieldUnknownException(String field, String targetClass) {
        super(ErrorCode.PERMISSION_COLUMN_EXCLUDED_FIELD_UNKNOWN, field, targetClass);
    }
}
