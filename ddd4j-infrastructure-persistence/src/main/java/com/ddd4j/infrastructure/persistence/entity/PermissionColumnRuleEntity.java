package com.ddd4j.infrastructure.persistence.entity;

import com.ddd4j.domain.util.IdGenerate;
import lombok.Data;
import org.springframework.data.annotation.*;
import org.springframework.data.relational.core.mapping.Column;
import org.springframework.data.relational.core.mapping.Table;

import java.time.LocalDateTime;

@Data
@Table("permission_column")
public class PermissionColumnRuleEntity {

    @Column("role_ids")
    private String roleIds;

    @Column("menu_id")
    private Long menuId;

    /**
     * 实体组：本期坐标改成"数据类 × 动作"后这个概念整体退场。
     * <p><b>库里从来没有这一列</b>（实测 {@code test_ddd_20261124} 与用户真实库都只有 13 列，
     * 11-16 那期的 DDL 从未执行），旧代码却带着 {@code @Column("entity_group")} ——
     * Spring Data R2DBC 会把它拼进 select，列权限台在本库是直接 {@code Unknown column} 报错。
     * 改成 {@code @Transient} 是为了先把这个坏状态摘掉：字段与 getter/setter 保留，
     * 剩下 26 个引用点按任务表序号 5/11 串行删除，删干净后本字段一起消失。
     */
    @Transient
    private String entityGroup;

    /**
     * 数据类全限定名（C-1 坐标之一，取值来自 F2 扫描清单）：空串 = 老行没有坐标，运行期按 fail-open 忽略。
     */
    @Column("target_class")
    private String targetClass;

    /**
     * 动作：{@code READ}/{@code CREATE}/{@code UPDATE} 三份互相独立的排除清单（v2 D1）。
     */
    @Column("action")
    private String action;

    /**
     * 排除清单（黑名单，C-2）：JSON 字符串数组，如 {@code ["phone","email"]}。
     * {@code NULL}/空数组 = 该动作下不屏蔽任何字段，与"根本没有这行 = 全可见"是同一结果、不同来源。
     */
    @Column("excluded_fields")
    private String excludedFields;

    /**
     * 第五类主体"部门以及以下"：根部门 id 的 JSON 数组，运行期递归展开（口径照 {@code RowScopeResolver}）。
     */
    @Column("dept_tree_ids")
    private String deptTreeIds;

    @Id
    @IdGenerate
    @Column("id")
    private Long id;

    @Column("dept_ids")
    private String deptIds;

    @Column("post_ids")
    private String postIds;

    @Column("user_ids")
    private String userIds;

    @CreatedBy
    @Column("create_by")
    private String createBy;

    @Column("field_rules")
    private String fieldRules;

    @LastModifiedBy
    @Column("update_by")
    private String updateBy;

    @CreatedDate
    @Column("create_time")
    private LocalDateTime createTime;

    @Column("delete_status")
    private Boolean deleteStatus;

    @Version
    @Column("version")
    private Integer version;

    @LastModifiedDate
    @Column("update_time")
    private LocalDateTime updateTime;

}
