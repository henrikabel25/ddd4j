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
     * 实体组（DDL D2 新增列，权限码前两段，如 {@code sys:user}、{@code gen:table}）：
     * 列范围解析按 (页面 menu_id, entity_group) 分桶，故映射必须到此为止——规则的写入与校验归批 4 Agent 6。
     */
    @Column("entity_group")
    private String entityGroup;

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
