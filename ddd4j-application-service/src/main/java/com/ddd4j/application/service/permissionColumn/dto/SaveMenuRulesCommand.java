package com.ddd4j.application.service.permissionColumn.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.io.Serializable;
import java.util.List;

/**
 * 按 <b>(数据类, 动作, 主体组)</b> 整组保存列权限规则（契约 C-1 坐标，D15）：语义 = 该组规则行的全量替换
 * （新增的插入、消失的物理删除、内容变化的更新）。端点名沿用 {@code saveByMenu}（F7 §7.2 明确不改名，
 * 免得为了名字再动一次菜单 api 登记），入参里已经没有菜单了。
 * <p>规则行无自然键，diff 按规则 id 匹配：带 id = 既有规则，不带 id = 新规则。
 * <p>{@code targetClass}/{@code action} 故意不加 {@code @NotNull}：空白与非法值要走值对象那条路
 * （1972/1973，带 i18n 文案），而不是被 bean validation 挡成 500。
 */
@Data
public class SaveMenuRulesCommand implements Serializable {

    /**
     * 数据类全限定名（坐标第一段，如 {@code com.ddd4j.application.service.user.dto.SysUserView}）：
     * 形式非法或不在扫描清单里 → 拒绝（1972）。
     */
    private String targetClass;

    /**
     * 动作（坐标第二段）：{@code READ}/{@code CREATE}/{@code UPDATE} 三值之一，大小写不敏感，否则拒绝（1973）。
     * 三份清单互相独立，一次提交只动一份。
     */
    private String action;

    /**
     * 主体组指纹（坐标第三段，{@code ruleConsole} 卡片原样回传）：本次整组替换只作用于这一组，
     * 别的主体组即便同 (数据类, 动作) 也不受影响。缺失即无法定位"替换哪一组"，与 {@code version} 同走边界校验。
     */
    @NotNull
    private String subjectKey;

    /**
     * 该组规则集合版本戳（{@code ruleConsole} 出参原样回传）：乐观锁比对，与库内当前戳不一致即并发冲突（V21）。
     */
    @NotNull
    private String version;

    @Valid
    private List<RuleItem> rules;

    @Data
    public static class RuleItem implements Serializable {

        /**
         * 既有规则 id（{@code ruleConsole} 出参原样回传）；新规则不传。
         */
        private Long id;

        private List<Long> roleIds;

        private List<Long> deptIds;

        /**
         * 第五类主体"部门以及以下"（03-UI稿 :140）：存根部门 id，运行期递归展开。
         */
        private List<Long> deptTreeIds;

        private List<Long> postIds;

        private List<Long> userIds;

        /**
         * 屏蔽字段（黑名单）：列表里的字段=不能看/不能改，<b>空数组=一个都不叉=全部可见</b>（D2/D20）。
         * 字段名不属于该数据类 → 拒绝（1974）。
         */
        private List<String> excludedFields;
    }
}
