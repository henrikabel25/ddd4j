package com.ddd4j.application.service.permissionRow.dto;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * 生效预览查询参数：按用户预览其多角色合并后的菜单/按钮/数据范围。
 * 两个过滤器都可空：{@code menuId} 只看某个菜单的功能权限，{@code targetClass} 只看某个数据类的行范围。
 */
@Data
public class PreviewQuery {

    @NotNull
    private Long userId;

    private Long menuId;

    /**
     * 行范围坐标：数据类全限定名（与运行期 {@code RowScopeResolver.resolve} 的入参同一个字符串）。
     */
    private String targetClass;
}
