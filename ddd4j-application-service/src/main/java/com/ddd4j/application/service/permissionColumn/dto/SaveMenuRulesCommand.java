package com.ddd4j.application.service.permissionColumn.dto;

import com.ddd4j.domain.permissionColumn.PermissionColumnRuleBasicInfo;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.io.Serializable;
import java.util.List;

/**
 * 按 <b>(页面, 实体组)</b> 全量保存列权限规则集合（D15）：语义 = 该 (页面,组) 规则行的全量替换
 * （新增的规则插入、消失的规则物理删除、内容变化的更新）。
 * 规则行无自然键，diff 按规则 id 匹配：带 id = 既有规则，不带 id = 新规则。
 * <p>{@code menuId} 的语义随 D1 由"按钮菜单 id"改为<b>页面菜单 id（menu_type=2）</b>；
 * {@code entityGroup} 为权限码前两段派生的实体组名（如 {@code sys:user}），空白/畸形会被值对象拒绝。
 */
@Data
public class SaveMenuRulesCommand implements Serializable {

    /**
     * 页面菜单 id（menu_type=2）。按钮/目录 id 会被服务端拒绝（D3，V15）。
     */
    @NotNull
    private Long menuId;

    /**
     * 实体组（权限码前两段，如 {@code sys:user}、{@code gen:table}）：本次全量替换只作用于该 (页面,组) 的规则行。
     * 组不属于该页 → 拒绝并列出该页合法组集合（D3/V30）。
     * <p>故意不加 {@code @NotNull}：空白/缺失组名要走值对象的 1969 分支（报"实体组形式非法"），
     * 而不是被 bean validation 挡成 501 —— 后者会让"留空组名"退化成 DDL 默认 {@code ''} 的静默失效行。
     */
    private String entityGroup;

    /**
     * 该 (页面,组) 规则集合版本戳（ruleConsole 出参原样回传）：乐观锁比对，与库内当前戳不一致即并发冲突（V21）。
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
