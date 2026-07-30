package com.springddd.application.service.permissionRow.dto;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * 生效预览查询参数：按用户预览其多角色合并后的菜单/按钮/数据范围；menuId 可选，用于过滤单个菜单。
 */
@Data
public class PreviewQuery {

    @NotNull
    private Long userId;

    private Long menuId;
}
