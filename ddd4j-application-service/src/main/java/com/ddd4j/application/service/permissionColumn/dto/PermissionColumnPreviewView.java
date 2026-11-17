package com.ddd4j.application.service.permissionColumn.dto;

import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.util.List;

/**
 * 列权限生效预览读模型（<b>D16 逐实体组</b>）：用户 + 每个已配规则的 <b>(页面, 实体组)</b> 一张卡，
 * 卡内是命中规则明细（主体已翻译为名称）与<b>经运行期全链路</b>（ADMIN 短路→页面坐标→缓存→api 定位组→并集）
 * 解析出的合并结果。admin/exempt=true 表示该用户拥有 ADMIN 角色，运行时豁免始终全字段（V14）。
 * <p>随坐标收敛删除的字段：{@code permission}、{@code api}（单按钮口径）、{@code fallbackFromMenuId}
 * （create→update 兄弟兜底，D8 已废除）；新增 {@code entityGroup}、{@code ownEndpoints}、{@code orphan}。
 * {@code menuId}/{@code menuName} 字段名保留，语义改为<b>页面</b>节点 id/名称（D1）。
 */
@Data
public class PermissionColumnPreviewView implements Serializable {

    @JsonSerialize(using = ToStringSerializer.class)
    private Long userId;

    private String username;

    private Boolean admin;

    /**
     * 被预览用户的主体画像：全部角色名、直属部门名（单个也放数组）、全部任职岗位名。
     * admin=true 时照常返回。
     */
    private Subjects subjects;

    private List<Item> items;

    @Data
    public static class Subjects implements Serializable {

        private List<String> roleNames;

        private List<String> deptNames;

        private List<String> postNames;
    }

    /**
     * 一张 (页面, 实体组) 卡片。
     */
    @Data
    public static class Item implements Serializable {

        /**
         * 页面菜单 id（menu_type=2；字段名沿用，语义已由按钮改为页面，D1）。
         */
        @JsonSerialize(using = ToStringSerializer.class)
        private Long menuId;

        /**
         * 页面名称（{@code sys_menu.name}）；页面已删除时为 {@code ""}。
         */
        private String menuName;

        /**
         * 实体组名（权限码前两段，D18）；{@code entity_group} 空白/畸形的历史行归到 {@code ""} 桶。
         */
        private String entityGroup;

        /**
         * 该 (页面,组) 本页登记的接口面（D5，升序）：只有这些接口参与剔列，
         * 其余被本页调用的跨页接口自动豁免（共享接口豁免文案由前端按本字段渲染，服务端不给文案）。
         */
        private List<String> ownEndpoints;

        /**
         * 孤儿组标记（D3）：true = 该 (页面,组) <b>运行期不生效</b>（fail-open 不剔列），与
         * {@code ColumnScopeResolver.buildPageCache} 的忽略条件同一口径：组名已不在本页"有已登记接口"的派生组集合内，
         * 或该组一个接口都没登记（{@code ownEndpoints} 为空）。配置台据此标注"该组已无接口，请重新配置"。
         */
        private Boolean orphan;

        /**
         * true = 该用户为 ADMIN，运行时豁免（mergedAll 恒为 true）。
         */
        private Boolean exempt;

        /**
         * 该 (页面,组) 下用户命中的规则明细（reasons 为主体命中原因，已翻译为名称）。
         */
        private List<Hit> hits;

        /**
         * 运行期全链路解析结果：true = 全部可见（无规则/未命中/orphan/ADMIN，fail-open）；
         * false = 按 mergedFields 白名单可见（可为空数组，V4/V9）。
         */
        private Boolean mergedAll;

        private List<FieldItem> mergedFields;
    }

    @Data
    public static class Hit implements Serializable {

        @JsonSerialize(using = ToStringSerializer.class)
        private Long ruleId;

        private List<String> reasons;

        private List<FieldItem> fieldRules;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class FieldItem implements Serializable {

        private String key;

        private String label;
    }
}
