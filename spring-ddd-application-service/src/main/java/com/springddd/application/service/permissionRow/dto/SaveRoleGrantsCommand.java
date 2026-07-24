package com.springddd.application.service.permissionRow.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.io.Serializable;
import java.util.List;

/**
 * 按角色全量保存授权集合：语义 = 该角色授权行的全量替换
 * （新增的行插入、消失的行删除、范围列变化的更新）。
 */
@Data
public class SaveRoleGrantsCommand implements Serializable {

    @NotNull
    private Long roleId;

    @Valid
    private List<GrantItem> grants;

    @Data
    public static class GrantItem implements Serializable {

        @NotNull
        private Long menuId;

        private List<Long> deptIds;

        private List<Long> deptTreeIds;

        private List<Long> postIds;

        private List<Long> userIds;
    }
}
