package com.ddd4j.application.service.permissionColumn.dto;

import com.ddd4j.domain.permissionColumn.PermissionColumnRuleBasicInfo;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.io.Serializable;
import java.util.List;

/**
 * 按按钮全量保存列权限规则集合：语义 = 该按钮规则行的全量替换
 * （新增的规则插入、消失的规则物理删除、内容变化的更新）。
 * 规则行无自然键，diff 按规则 id 匹配：带 id = 既有规则，不带 id = 新规则。
 */
@Data
public class SaveMenuRulesCommand implements Serializable {

    @NotNull
    private Long menuId;

    /**
     * 规则集合版本戳（ruleConsole 出参原样回传）：乐观锁比对，与库内当前戳不一致即并发冲突。
     */
    @NotNull
    private String version;

    @Valid
    private List<RuleItem> rules;

    @Data
    public static class RuleItem implements Serializable {

        /**
         * 既有规则 id（ruleConsole 出参原样回传）；新规则不传。
         */
        private Long id;

        private List<Long> roleIds;

        private List<Long> deptIds;

        private List<Long> postIds;

        private List<Long> userIds;

        private List<PermissionColumnRuleBasicInfo.FieldRule> fieldRules;
    }
}
