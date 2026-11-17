package com.ddd4j.application.service.permissionColumn.dto;

import com.ddd4j.domain.permissionColumn.PermissionColumnRuleBasicInfo;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import lombok.Data;

import java.io.Serializable;
import java.util.List;

/**
 * 列权限规则控制台组合查询结果（契约 C-5，子域 1 读模型）：一次返回渲染所需全部数据。
 * <p><b>结构随 D1/D18 由"一按钮一规则集"改为"一页面逐实体组"</b>：顶层不再有 {@code rules}/{@code version}，
 * 每个实体组一份卡片（规则 + 该组本页接口面 + 锁定字段 + 元数据候选 + 孤儿组标记 + 组内版本戳）。
 * {@code menuId} 字段名保留，语义改为<b>页面</b>菜单 id（menu_type=2）。
 * <p>读模型不校验页面节点类型：传按钮/目录 id 时派生不出组、也查不到规则行，{@code groups} 为空数组 ——
 * 配置台据此渲染"规则只能配在页面"空态（V14），无需服务端报错。
 */
@Data
public class RuleConsoleView implements Serializable {

    /**
     * 页面菜单 id（menu_type=2）。字段名沿用 {@code menuId} 以少改一处协议，语义已由按钮改为页面（D1）。
     */
    @JsonSerialize(using = ToStringSerializer.class)
    private Long menuId;

    /**
     * 页面名称（{@code sys_menu.name}）；菜单不存在时为 {@code null}。
     */
    private String menuName;

    /**
     * 逐组卡片：派生组全集 + 规则行里出现的孤儿组（后者 {@code orphan=true}），按组名升序。
     * <b>顶层不再返回整页版本戳</b>：乐观锁粒度已改为 (页面, 实体组) 集合（D15），戳在每组卡片里各一份。
     */
    private List<GroupConsole> groups;

    /**
     * 一个实体组的配置面：既有规则 + 该组本页接口 + 置灰锁定字段 + 元数据候选 + 组集合版本戳。
     */
    @Data
    public static class GroupConsole implements Serializable {

        /**
         * 实体组名（权限码前两段，如 {@code sys:user}、{@code gen:columns}）。
         */
        private String entityGroup;

        /**
         * 该 (页面,组) 的既有规则（保存时 id 原样回传）。
         */
        private List<RuleItem> rules;

        /**
         * 该 (页面,组) 规则集合版本戳（count:sum(version):max(update_time)）：
         * 保存时须原样回传 {@code saveByMenu} 做乐观锁比对（D15/V21）；无规则时为 {@code "0:0:0"}。
         */
        private String version;

        /**
         * 该组在本页登记的接口面（D5："本页该组接口"才参与剔列；空数组 = 孤儿组，运行期 fail-open）。
         */
        private List<String> ownEndpoints;

        /**
         * 建议探测的读接口（D12，{@code ownEndpoints} 去掉写接口后的稳定子集，<b>按探测优先级排序，前端取第 0 条
         * 探测一次即可</b>：{@code index/list/page} 优先，其次 {@code query} 与 {@code get} 前缀，
         * 最后 {@code recycle/tree/all}）；
         * 空数组 = 该组没有可读列表接口（如权限控制台自身、无后端的静态页），前端降级为元数据 + 手工补录。
         */
        private List<String> listApis;

        /**
         * 锁定字段（D6 结构 ∪ D11 必填）：配置台置灰不可取消。
         */
        private List<String> lockedFields;

        /**
         * 必填字段（D11）：白名单缺任一即拒绝保存（错误信息列出缺哪些，V11）。
         */
        private List<String> requiredFields;

        /**
         * 结构字段（D6）：永不剔除，但<b>不</b>参与必填拒绝（读侧强制保留，勾不勾都可见）。
         */
        private List<String> structFields;

        /**
         * 元数据候选（D12 第一优先级，来自 {@code gen_columns}）；空数组 = 元数据缺失，前端降级为探测 + 手工补录。
         */
        private List<FieldCandidateView> metaCandidates;

        /**
         * 服务端可确定的<b>候选全集</b>（D12 并集在服务端做，前端不许再拼一份口径）：
         * {@code metaCandidates ∪ structFields ∪ requiredFields}，按 key 去重、保留先出现的 label
         * （元数据带中文注释优先，结构/必填的 label 即 key 本身）。
         * <p>前端把 {@code listApis[0]} 探测到的响应 key 并到本数组<b>之后</b>即为配置台完整清单；
         * 与 {@code PermissionColumnRuleQueryService.fieldCandidates(pageId, group)} 返回的 {@code candidates} 同一段代码产出。
         */
        private List<FieldCandidateView> candidates;

        /**
         * 孤儿组标记（D3）：true = <b>该 (页面,组) 运行期不生效</b>（fail-open 全可见、不剔列），
         * 判定条件与 {@code ColumnScopeResolver.buildPageCache} 的忽略条件逐字对齐，两种成因：
         * ① 规则行里的组名已不在本页派生组集合内（权限码被改动/接口被删）；
         * ② 组名派生得出但该组一个接口都没登记（{@code ownEndpoints} 为空数组）。
         * 配置台据此标注"该组已无接口，请重新配置"。成因 ② 仍可正常保存（V30 只拒成因 ①），
         * 且 {@code lockedFields}/{@code requiredFields}/{@code metaCandidates} 照常返回，接口登记上即自动生效。
         */
        private boolean orphan;
    }

    /**
     * 字段候选项：{@code key} = 响应字段名，{@code label} = 展示名。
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

        private List<Long> roleIds;

        private List<Long> deptIds;

        private List<Long> postIds;

        private List<Long> userIds;

        private List<PermissionColumnRuleBasicInfo.FieldRule> fieldRules;
    }
}
