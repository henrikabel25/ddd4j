package com.ddd4j.application.service.permissionColumn.dto;

import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import lombok.Data;

import java.io.Serializable;

/**
 * 通用 CRUD 列表出参（{@code /index}、{@code /recycle}）：字段与库里实际存在的列一一对应。
 * <p>老坐标列 {@code entity_group} 库里从来没有、{@code field_rules} 本期代码不再读写
 * （F1 §1.1，实体上是 {@code @Transient}）—— 两个字段一并从出参消失，
 * {@code menuId} 仍列出，它是历史行的唯一溯源线索。
 */
@Data
public class PermissionColumnRuleView implements Serializable {

    @JsonSerialize(using = ToStringSerializer.class)
    private Long id;

    @JsonSerialize(using = ToStringSerializer.class)
    private Long menuId;

    /**
     * 数据类全限定名（坐标第一段）。
     */
    private String targetClass;

    /**
     * 动作（坐标第二段）：READ / CREATE / UPDATE。
     */
    private String action;

    private String roleIds;

    private String deptIds;

    /**
     * 第五类主体"部门以及以下"：根部门 id 的 JSON 数组。
     */
    private String deptTreeIds;

    private String postIds;

    private String userIds;

    /**
     * 屏蔽字段黑名单（JSON 字符串数组）：数组里的字段=不能看/不能改，空数组=全可见。
     */
    private String excludedFields;

}
