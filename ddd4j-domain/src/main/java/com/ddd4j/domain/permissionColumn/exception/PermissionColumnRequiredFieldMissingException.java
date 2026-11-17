package com.ddd4j.domain.permissionColumn.exception;

import com.ddd4j.domain.DomainException;
import com.ddd4j.domain.util.ErrorCode;

import java.util.Collection;
import java.util.stream.Collectors;

/**
 * 字段白名单缺该实体组的必填字段（D11：把旧 D15 的"新增事后失败"前移为保存时不变量，V11）。
 * <p>必填来源 {@code FieldLockMetadata.requiredFields(pageId, entityGroup)}（双轨：codegen 模块取
 * {@code gen_columns} 的 form_visible=1 且 form_required=1；内置页面取后端常量表），
 * 错误信息列出缺哪几个字段，管理员补勾即可。结构字段（D6）不在本拒绝面内——它们由读侧强制保留，
 * 白名单里勾不勾都不影响可见性，故缺 {@code id} 不拒绝保存。
 */
public class PermissionColumnRequiredFieldMissingException extends DomainException {

    public PermissionColumnRequiredFieldMissingException(String entityGroup, Collection<String> missingFields) {
        super(ErrorCode.PERMISSION_COLUMN_REQUIRED_FIELD_MISSING, entityGroup, join(missingFields));
    }

    private static String join(Collection<String> missingFields) {
        if (missingFields == null || missingFields.isEmpty()) {
            return "[]";
        }
        return missingFields.stream().sorted().collect(Collectors.joining(", ", "[", "]"));
    }
}
