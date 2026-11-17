package com.ddd4j.application.service.permissionColumn.dto;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.io.Serializable;

/**
 * 列权限生效预览查询参数（D16）：按用户预览其在全部已配规则的 <b>(页面, 实体组)</b> 下的命中规则与并集结果。
 * <p>{@code menuId} 为可选的<b>页面</b>菜单 id（menu_type=2）：传了就只看该页的组卡（配置台"本页预览"用），
 * 不传则遍历全部配了规则的页面。按钮/目录 id 不会报错——坐标收敛后规则行只存页面 id，
 * 传非页面 id 得到空 {@code items}（与 V14 空态口径一致）。
 */
@Data
public class PermissionColumnPreviewQuery implements Serializable {

    @NotNull
    private Long userId;

    /**
     * 页面菜单 id（可选，字段名沿用 {@code menuId}，语义已由按钮改为页面，D1）。
     */
    private Long menuId;
}
