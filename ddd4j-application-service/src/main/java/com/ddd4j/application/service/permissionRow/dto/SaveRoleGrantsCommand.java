package com.ddd4j.application.service.permissionRow.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.io.Serializable;
import java.util.List;

/**
 * 按角色全量保存授权集合：语义 = 该角色授权行的全量替换
 * （新增的行插入、消失的行删除、范围列变化的更新）。
 * <p>"能不能进"（{@link GrantItem}，坐标是菜单）与"能看哪些行"（{@link ScopeItem}，坐标是数据类）
 * 是两件事，各自全量替换：前者写 {@code permission_row}，后者写 {@code permission_scope}。
 */
@Data
public class SaveRoleGrantsCommand implements Serializable {

    @NotNull
    private Long roleId;

    /**
     * 授权集合版本戳（grantConsole 出参原样回传）：乐观锁比对，与库内当前戳不一致即并发冲突。
     */
    @NotNull
    private String version;

    @Valid
    private List<GrantItem> grants;

    /**
     * 行范围全量替换：坐标是 (角色, 数据类)。null / 空表 = 该角色一条范围都没有（运行期按"不限制"口径处理）。
     */
    @Valid
    private List<ScopeItem> scopes;

    @Data
    public static class GrantItem implements Serializable {

        @NotNull
        private Long menuId;

        /**
         * 老口径遗留：范围列本期起只停写不删列，{@code saveByRole} 不再读这四个字段，
         * 库里现值原样保留（迁移脚本按它把老数据搬进 {@code permission_scope}）。
         */
        private List<Long> deptIds;

        private List<Long> deptTreeIds;

        private List<Long> postIds;

        private List<Long> userIds;
    }

    /**
     * 单个数据类的行范围。四个维度全空 = 该数据类全部数据可见（不是拒绝），
     * 所以"想放开某一类"要留一行空范围，而不是删掉这行——删掉等于该坐标从未配置。
     */
    @Data
    public static class ScopeItem implements Serializable {

        /**
         * 数据类全限定名，须在扫描清单内且是读侧 View 类，否则 1977。
         */
        @NotBlank
        private String targetClass;

        private List<Long> deptIds;

        private List<Long> deptTreeIds;

        private List<Long> postIds;

        private List<Long> userIds;
    }
}
