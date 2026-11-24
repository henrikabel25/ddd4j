package com.ddd4j.application.service.permissionColumn.dto;

import lombok.Data;

import java.io.Serializable;
import java.util.List;

/**
 * 通用 CRUD 单条入参（{@code /create}、{@code /update}）：坐标与配置台同一套
 * （数据类 × 动作 + 五类主体 + 屏蔽字段黑名单），校验也走同一条路（见
 * {@code PermissionColumnRuleCommandService.create/update}），否则通用端点能绕过配置台写出运行期永不生效的脏行。
 */
@Data
public class PermissionColumnRuleCommand implements Serializable {

    private Long id;

    /**
     * 数据类全限定名（坐标第一段）：形式非法或不在扫描清单里 → 1972。
     */
    private String targetClass;

    /**
     * 动作（坐标第二段）：不在三值内 → 1973。
     */
    private String action;

    private List<Long> roleIds;

    private List<Long> deptIds;

    /**
     * 第五类主体"部门以及以下"：根部门 id，运行期递归展开子部门。
     */
    private List<Long> deptTreeIds;

    private List<Long> postIds;

    private List<Long> userIds;

    /**
     * 屏蔽字段（黑名单）：空数组 = 一个都不叉 = 全部可见；字段名不属于该数据类 → 1974。
     */
    private List<String> excludedFields;

    private Boolean deleteStatus;

}
