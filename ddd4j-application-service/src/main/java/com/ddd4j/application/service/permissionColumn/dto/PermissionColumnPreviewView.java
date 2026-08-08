package com.ddd4j.application.service.permissionColumn.dto;

import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.util.List;

/**
 * 列权限生效预览读模型：用户 + 每个已配规则按钮的命中规则明细（主体已翻译为名称）
 * 与经 ColumnScopeResolver 全链路（缓存→按钮定位→主体匹配→并集/create兜底）解析出的合并结果。
 * admin/exempt=true 表示该用户拥有 ADMIN 角色，运行时豁免始终全字段（V14）。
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

    @Data
    public static class Item implements Serializable {

        @JsonSerialize(using = ToStringSerializer.class)
        private Long menuId;

        private String menuName;

        private String permission;

        private String api;

        /**
         * true = 该用户为 ADMIN，运行时豁免（mergedAll 恒为 true）。
         */
        private Boolean exempt;

        /**
         * create 兄弟兜底来源按钮 id（仅 create 按钮无规则、共用同页面 update 按钮规则时非空，V6）。
         */
        @JsonSerialize(using = ToStringSerializer.class)
        private Long fallbackFromMenuId;

        /**
         * 该按钮下用户命中的规则明细（reasons 为主体命中原因，已翻译为名称）。
         */
        private List<Hit> hits;

        /**
         * resolver 全链路解析结果：true = 全部可见（fail-open）；false = 按 mergedFields 白名单可见（可为空数组）。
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
