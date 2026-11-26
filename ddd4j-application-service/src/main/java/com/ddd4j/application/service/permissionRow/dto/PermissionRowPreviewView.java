package com.ddd4j.application.service.permissionRow.dto;

import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import lombok.Data;

import java.io.Serializable;
import java.util.List;

/**
 * 生效预览读模型：用户的角色列表 + 每个已授权菜单的功能权限（按钮）、各角色范围（目标已翻译为名称）、合并结果。
 * admin=true 表示该用户拥有 ADMIN 角色，不受行级数据权限限制。
 */
@Data
public class PermissionRowPreviewView implements Serializable {

    @JsonSerialize(using = ToStringSerializer.class)
    private Long userId;

    private String username;

    private Boolean admin;

    private List<RoleItem> roles;

    private List<MenuItem> menus;

    /**
     * 行范围（坐标 = 数据类）：该用户全部角色在 {@code permission_scope} 上的配置与合并结果。
     */
    private List<DataClassItem> dataClasses;

    @Data
    public static class RoleItem implements Serializable {

        @JsonSerialize(using = ToStringSerializer.class)
        private Long roleId;

        private String roleCode;

        private String roleName;
    }

    @Data
    public static class MenuItem implements Serializable {

        @JsonSerialize(using = ToStringSerializer.class)
        private Long menuId;

        private String menuName;

        /**
         * 该菜单下全部按钮（含未授权），granted 标记该用户是否拥有。
         */
        private List<ButtonItem> buttons;

        /**
         * 各角色在该菜单的范围配置（目标 ID 已翻译为名称）。
         */
        private List<RoleScopeItem> roleScopes;

        /**
         * 多角色并集合规结果。
         */
        private MergedScope merged;
    }

    @Data
    public static class DataClassItem implements Serializable {

        /**
         * 数据类全限定名。
         */
        private String targetClass;

        private String simpleName;

        /**
         * 该类是否还在代码扫描清单里。false = 类已改名/删除，这条范围不生效（界面标红，不必再去猜列表为什么没变）。
         */
        private Boolean known;

        /**
         * 各角色的范围配置（目标 ID 已翻译为名称）。
         */
        private List<RoleScopeItem> roleScopes;

        /**
         * 多角色并集合规结果，与运行期同一条 {@code RowScopeResolver.mergeScopes}。
         */
        private MergedScope merged;
    }

    @Data
    public static class ButtonItem implements Serializable {

        private String name;

        private String permission;

        private Boolean granted;
    }

    @Data
    public static class RoleScopeItem implements Serializable {

        @JsonSerialize(using = ToStringSerializer.class)
        private Long roleId;

        private String roleName;

        /**
         * All five dimensions empty means every row is visible.
         */
        private Boolean all;

        private List<String> deptNames;

        private List<String> deptTreeNames;

        private List<String> postNames;

        private List<String> usernames;

        private List<String> roleNames;
    }

    @Data
    public static class MergedScope implements Serializable {

        private Boolean all;

        private Integer visibleCount;

        private List<String> visibleUsernames;
    }
}
