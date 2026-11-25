package com.ddd4j.application.service.permissionColumn.dto;

import lombok.Data;

import java.io.Serializable;
import java.util.List;

/**
 * 数据清单条目（左侧面板用）：一个数据类的基本信息。
 * <p>来源：{@link com.ddd4j.application.service.permissionColumn.ScannedClass}，
 * 只暴露前端渲染需要的字段，不泄露内部结构。
 */
@Data
public class DataClassSummaryView implements Serializable {

    /**
     * 数据类全限定名（坐标第一段）。
     */
    private String targetClass;

    /**
     * 数据类简单名（如 {@code SysUserView}）：界面标题用。
     */
    private String simpleName;

    /**
     * 扫描到的"哪些页面在用这份数据"（路径前缀，用于配置台左栏分组显示）。
     */
    private List<String> pagePaths;

    /**
     * 该类是否在扫描出的数据清单里。false = 代码里已不存在这个类（改名/删除），规则不生效。
     */
    private boolean known;
}
