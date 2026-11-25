package com.ddd4j.application.service.permissionColumn.dto;

import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import lombok.Data;

import java.io.Serializable;
import java.util.List;

/**
 * 配置台一次取数的全部数据（契约 C-5）：<b>一个数据类</b>的字段面 + 三个动作各自的规则卡片。
 * <p>结构随 C-1 坐标由"页面 × 实体组"改为"数据类 × 动作 × 主体组"：顶层不再有 {@code menuId}/
 * {@code menuName}/{@code groups}，动作卡片里的规则按<b>主体组</b>铺开，版本戳跟着主体组走（D15）。
 * <p>{@code known=false}（类不在扫描清单里）不是错误：字段面为空、既有规则照常返回，
 * 配置台据此出红字提示并提供删除/迁移入口（v1 #13）。
 */
@Data
public class RuleConsoleView implements Serializable {

    /**
     * 数据类全限定名（坐标第一段）。
     */
    private String targetClass;

    /**
     * 数据类简单名（如 {@code SysUserView}）：界面标题用，省得前端自己截包名。
     */
    private String simpleName;

    /**
     * 该类是否在扫描出的数据清单里。false = 代码里已不存在这个类（改名/删除），规则不生效。
     */
    private boolean known;

    /**
     * 当前登录用户是否 owner（服务端判 {@code sys_role.owner_status}，D7 双重校验口径）。
     * <p>配置台的「刷新数据清单」按钮与"全字段候选可放宽"据此显示（F8 明确<b>不许前端自判</b>）：
     * 非 owner 只看到自己可见的字段、没有去叉入口、其余只给数字 N（A7/A8）。
     */
    private boolean owner;

    /**
     * 扫描到的"哪些页面在用这份数据"（路径前缀，用于配置台左栏分组显示）。
     */
    private List<String> pagePaths;

    /**
     * 候选字段全集（扫描到的字段 ∪ 规则里已屏蔽但已扫不到的字段）。
     * <b>服务端算好下发</b>，前端不许再拼一份口径；label 目前等于 key（扫描产物只有源码字段名，没有中文注释）。
     */
    private List<FieldCandidateView> candidates;

    /**
     * 结构字段（D6）：永不许屏蔽，配置台置灰。
     */
    private List<String> structFields;

    /**
     * 必填字段（D11）：永不许屏蔽，配置台置灰并提示原因。
     */
    private List<String> requiredFields;

    /**
     * 置灰集 = 结构字段 ∪ 必填字段（保存时同一条拒绝判据，1971）。
     */
    private List<String> lockedFields;

    /**
     * 三份动作卡片，固定顺序 READ / CREATE / UPDATE（互相独立，一次保存只动一份）。
     */
    private List<ActionConsole> actions;

    /**
     * 一个动作的配置面：该 (数据类, 动作) 下按主体组铺开的规则，每条带自己那一组的版本戳。
     */
    @Data
    public static class ActionConsole implements Serializable {

        /**
         * 动作名：{@code READ}/{@code CREATE}/{@code UPDATE}。
         */
        private String action;

        /**
         * 该动作下的规则（按主体组指纹升序）；空数组 = 一份规则都没配 = 该动作全部字段可见（D2）。
         */
        private List<RuleItem> rules;
    }

    /**
     * 字段候选项：{@code key} = 字段名（与响应/表单里的键精确相等），{@code label} = 展示名。
     */
    @Data
    public static class FieldCandidateView implements Serializable {

        private String key;

        private String label;
    }

    @Data
    public static class RuleItem implements Serializable {

        @JsonSerialize(using = ToStringSerializer.class)
        private Long id;

        /**
         * 主体组指纹（坐标第三段）：保存时原样回传 {@code saveByMenu} 定位"替换哪一组"。
         */
        private String subjectKey;

        /**
         * 该主体组规则集合版本戳（{@code count:sum(version):sum(id):max(update_time)}）：
         * 保存时须原样回传做乐观锁比对（D15/V21）；本组一行都没有时为 {@code "0:0:0:0"}。
         */
        private String version;

        private List<Long> roleIds;

        private List<Long> deptIds;

        /**
         * 第五类主体"部门以及以下"：根部门 id，运行期递归展开。
         */
        private List<Long> deptTreeIds;

        private List<Long> postIds;

        private List<Long> userIds;

        /**
         * 屏蔽字段（黑名单）：数组里的字段=不能看/不能改，<b>空数组=一个都不叉=全部可见</b>（D2/D20）。
         */
        private List<String> excludedFields;
    }
}
