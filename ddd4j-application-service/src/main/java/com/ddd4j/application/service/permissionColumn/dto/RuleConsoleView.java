package com.ddd4j.application.service.permissionColumn.dto;

import com.ddd4j.domain.permissionColumn.PermissionColumnRuleBasicInfo;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import lombok.Data;

import java.io.Serializable;
import java.util.List;

/**
 * 列权限规则控制台组合查询结果：按钮菜单 id + 该按钮既有规则列表 + 规则集合版本戳。
 */
@Data
public class RuleConsoleView implements Serializable {

    @JsonSerialize(using = ToStringSerializer.class)
    private Long menuId;

    private List<RuleItem> rules;

    /**
     * 规则集合版本戳（count:sum(version):max(update_time)）：该按钮规则行任何增删改都会改变，
     * 保存时须原样回传 saveByMenu 做乐观锁比对。
     */
    private String version;

    @Data
    public static class RuleItem implements Serializable {

        @JsonSerialize(using = ToStringSerializer.class)
        private Long id;

        private List<Long> roleIds;

        private List<Long> deptIds;

        private List<Long> postIds;

        private List<Long> userIds;

        private List<PermissionColumnRuleBasicInfo.FieldRule> fieldRules;
    }
}
