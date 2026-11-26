package com.ddd4j.application.service.permissionColumn.dto;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.io.Serializable;

/**
 * 列权限生效预览查询参数（<b>序号 13 起坐标 = (数据类, 动作)</b>）：按用户预览他在各
 * {@code (targetClass, READ|CREATE|UPDATE)} 上被屏蔽的列。
 * <p>{@code targetClass} 为可选的数据类全限定名：传了就只看该数据类（配置台"本页预览"用，
 * 配合当前选中的类），不传则遍历所有配了规则的数据类。
 */
@Data
public class PermissionColumnPreviewQuery implements Serializable {

    @NotNull
    private Long userId;

    /**
     * 数据类全限定名（可选，坐标第一段；空白按未传处理）。
     */
    private String targetClass;
}
