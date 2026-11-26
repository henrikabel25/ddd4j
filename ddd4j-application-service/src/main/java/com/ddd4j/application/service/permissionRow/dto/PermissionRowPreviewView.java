package com.ddd4j.application.service.permissionRow.dto;

import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import lombok.Data;

import java.io.Serializable;
import java.util.List;

/**
 * Effect preview read model: roles, button grants, per-role scope, merged union.
 * admin=true: the user holds ADMIN, so no row limit applies.
 */
@Data
public class PermissionRowPreviewView implements Serializable {

    @JsonSerialize(using = ToStringSerializer.class)
    private Long userId;

    private String username;

    private Boolean admin;

    private List<RoleItem> roles;

    private List<MenuItem> menus;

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
         * Every button of the menu, flagged granted or not.
         */
        private List<ButtonItem> buttons;

        /**
         * Per-role scope for this menu, ids resolved to names.
         */
        private List<RoleScopeItem> roleScopes;

        /**
         * Union across the user roles.
         */
        private MergedScope merged;
    }

    @Data
    public static class DataClassItem implements Serializable {

        private String targetClass;

        private String simpleName;

        private Boolean known;

        private List<RoleScopeItem> roleScopes;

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
