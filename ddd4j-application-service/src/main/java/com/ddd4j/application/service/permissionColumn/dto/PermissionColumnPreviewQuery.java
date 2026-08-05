package com.ddd4j.application.service.permissionColumn.dto;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.io.Serializable;

/**
 * 列权限生效预览查询参数：按用户预览其在全部已配规则按钮下的命中规则与并集结果。
 */
@Data
public class PermissionColumnPreviewQuery implements Serializable {

    @NotNull
    private Long userId;
}
