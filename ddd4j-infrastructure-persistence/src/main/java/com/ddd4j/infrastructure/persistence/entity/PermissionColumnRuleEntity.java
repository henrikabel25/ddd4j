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

    /**
     * 旧坐标（页面菜单 id）：本期起<b>代码不再写它</b>，列保留不删（F1 §1.1），历史行的值原样留着。
     * <p>{@code menu_id} 列在 DDL 里由 {@code NOT NULL} 改为可空（见 {@code sql/04-ddl-permission-column-blacklist.sql}）——
     * 本列必须保持映射（不能像 {@link #entityGroup} 那样 {@code @Transient}）：
     * {@code findByMenuIdIn}/{@code cascadeWipeByMenuIds} 这些派生查询按属性名找列，属性一 transient 就整体报
     * {@code RepositoryException}；页面坐标的退场随序号 12 的失效规则一起收尾。
     */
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

    /**
     * 旧白名单 JSON（{@code [{key,label}]}）：黑名单语义下这列没有对应概念，本期代码<b>不再读写</b>它。
     * <p>{@code @Transient} 而不是"留着映射但写 null"：留着映射会让每次 UPDATE 都把历史值清空，
     * 而 F1 §1.1 的口径是列保留不删、内容也原样留着。列本身仍在库里（本库实测存在，有的环境不存在）。
     */
    @Transient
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
