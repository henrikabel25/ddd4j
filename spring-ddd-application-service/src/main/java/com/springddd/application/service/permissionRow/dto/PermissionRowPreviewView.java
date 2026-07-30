package com.springddd.application.service.permissionRow.dto;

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
         * 四个维度全空 = 全部数据（默认）。
         */
        private Boolean all;

        private List<String> deptNames;

        private List<String> deptTreeNames;

        private List<String> postNames;

        private List<String> usernames;
    }

    @Data
    public static class MergedScope implements Serializable {

        private Boolean all;

        private Integer visibleCount;

        private List<String> visibleUsernames;
    }
}
