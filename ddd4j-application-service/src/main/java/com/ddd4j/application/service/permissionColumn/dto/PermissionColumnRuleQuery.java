package com.ddd4j.application.service.permissionColumn.dto;

import lombok.Data;
import lombok.experimental.FieldNameConstants;
import java.io.Serializable;

/**
 * 通用 CRUD 列表过滤条件：按新坐标 (数据类, 动作) + 五类主体过滤。
 * <p>{@code entityGroup}/{@code fieldRules} 两个过滤项随列退场（库里无该列 / 代码不再读写），
 * 留着只会让列表在传参时报 {@code Unknown column}。
 */
@Data
@FieldNameConstants
public class PermissionColumnRuleQuery implements Serializable {

    private String roleIds;

    private Long menuId;

    /**
     * 数据类全限定名（坐标第一段），精确相等；空白 = 不过滤。
     */
    private String targetClass;

    /**
     * 动作（坐标第二段）：{@code READ}/{@code CREATE}/{@code UPDATE}，精确相等；空白 = 不过滤。
     */
    private String action;

    private Long id;

    private String deptIds;

    private String deptTreeIds;

    private String postIds;

    private String userIds;

    private Boolean deleteStatus;

}
