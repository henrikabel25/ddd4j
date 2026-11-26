package com.ddd4j.application.service.permissionRow.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.io.Serializable;
import java.util.List;

/**
 * Full replacement of one role's grants. Menu visibility ({@link GrantItem}, keyed by menu)
 * and row scope ({@link ScopeItem}, keyed by data class) are replaced independently.
 */
@Data
public class SaveRoleGrantsCommand implements Serializable {

    @NotNull
    private Long roleId;

    /** Version stamp echoed back from grantConsole; mismatch means a concurrent save happened. */
    @NotNull
    private String version;

    @Valid
    private List<GrantItem> grants;

    /** Empty means the role has no scope row at all, which the resolver reads as unrestricted. */
    @Valid
    private List<ScopeItem> scopes;

    @Data
    public static class GrantItem implements Serializable {

        @NotNull
        private Long menuId;

        /** Legacy columns of permission_row: no longer read or written, kept for payload compatibility. */
        private List<Long> deptIds;

        private List<Long> deptTreeIds;

        private List<Long> postIds;

        private List<Long> userIds;
    }

    /**
     * Row scope of one data class. All five dimensions empty means every row is visible,
     * so opening a class up keeps an empty row rather than deleting it.
     */
    @Data
    public static class ScopeItem implements Serializable {

        /** Fully qualified data class name, must be a read-side view of the scan inventory. */
        @NotBlank
        private String targetClass;

        private List<Long> deptIds;

        private List<Long> deptTreeIds;

        private List<Long> postIds;

        private List<Long> userIds;

        private List<Long> roleIds;
    }
}
