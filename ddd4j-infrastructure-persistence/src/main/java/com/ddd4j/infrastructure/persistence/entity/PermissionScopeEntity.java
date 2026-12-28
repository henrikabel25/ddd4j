package com.ddd4j.infrastructure.persistence.entity;

import com.feiniaojin.ddd.segmentid.annotation.GeneratedId;
import lombok.Data;
import org.springframework.data.annotation.CreatedBy;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.LastModifiedBy;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.annotation.Version;
import org.springframework.data.relational.core.mapping.Column;
import org.springframework.data.relational.core.mapping.Table;

import java.time.LocalDateTime;

/**
 * Row scope fact table, keyed by (roleId, targetClass).
 * A missing row or a row whose five dimension columns are all empty means unrestricted
 * for that data class; multiple rows for the same key are unioned.
 */
@Data
@Table("permission_scope")
public class PermissionScopeEntity {

    @Id
    @GeneratedId(bizTag = "permission_scope")
    @Column("id")
    private Long id;

    @Column("role_id")
    private Long roleId;

    @Column("target_class")
    private String targetClass;

    /** Departments the user must belong to directly. */
    @Column("dept_ids")
    private String deptIds;

    /** Departments expanded with their whole subtree at runtime. */
    @Column("dept_tree_ids")
    private String deptTreeIds;

    /** Users holding one of these posts. */
    @Column("post_ids")
    private String postIds;

    /** Explicitly listed users. */
    @Column("user_ids")
    private String userIds;

    /** Members of these roles, expanded through sys_user_role. */
    @Column("role_ids")
    private String roleIds;

    @CreatedBy
    @Column("create_by")
    private String createBy;

    @LastModifiedBy
    @Column("update_by")
    private String updateBy;

    @CreatedDate
    @Column("create_time")
    private LocalDateTime createTime;

    @LastModifiedDate
    @Column("update_time")
    private LocalDateTime updateTime;

    @Column("delete_status")
    private Boolean deleteStatus;

    @Version
    @Column("version")
    private Integer version;
}
