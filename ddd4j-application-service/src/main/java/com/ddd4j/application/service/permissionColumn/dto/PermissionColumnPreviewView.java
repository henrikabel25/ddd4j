package com.ddd4j.application.service.permissionColumn.dto;

import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import lombok.Data;

import java.io.Serializable;
import java.util.List;

/**
 * 列权限生效预览读模型（<b>序号 13 起坐标 = (数据类, 动作)</b>）：一个用户 + 规则行里出现过的每个
 * <b>{@code (targetClass, action)}</b> 一张卡，卡内是命中该用户的规则明细（主体 id 已翻译为名称）与这些规则
 * 黑名单字段的<b>并集</b>——即该用户在这个数据类、这个动作上真正看不到的列。
 * <p>随坐标收敛删除的字段：{@code menuId}/{@code menuName}、{@code entityGroup}、{@code ownEndpoints}、
 * {@code orphan}、{@code mergedAll}/{@code mergedFields}、{@code permission}、{@code api}。
 * 其中 {@code mergedAll} 是旧白名单语义的产物：黑名单下"未命中"与"命中但一个叉都没打"都是
 * {@code mergedExcluded} 空数组，不需要第二个标志位（D20）。
 * <p>{@code exempt=true} 表示该用户拥有 ADMIN 角色，运行期短路不剔列（D9）。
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
     * 一张 {@code (数据类, 动作)} 卡片。
     */
    @Data
    public static class Item implements Serializable {

        /**
         * 数据类全限定名（坐标第一段）。
         */
        private String targetClass;

        /**
         * 动作（坐标第二段）：{@code READ} / {@code CREATE} / {@code UPDATE}。
         */
        private String action;

        /**
         * true = 该用户为 ADMIN，运行期豁免不剔列（因此 {@code hits} 为空、{@code mergedExcluded} 为空数组）。
         */
        private Boolean exempt;

        /**
         * 该坐标下命中该用户的规则明细（reasons 为主体命中原因，已翻译为名称）。
         */
        private List<Hit> hits;

        /**
         * 命中规则 {@code excluded_fields} 的并集 = 该用户在这个动作上真正看不到的列（字段名升序）。
         * 空数组 = 不屏蔽任何列（无规则命中 / ADMIN 豁免，两者在黑名单语义下同一件事）。
         */
        private List<String> mergedExcluded;
    }

    @Data
    public static class Hit implements Serializable {

        @JsonSerialize(using = ToStringSerializer.class)
        private Long ruleId;

        private List<String> reasons;

        /**
         * 这条规则屏蔽的列名（黑名单，非白名单；字段名升序）。
         */
        private List<String> excludedFields;
    }
}
