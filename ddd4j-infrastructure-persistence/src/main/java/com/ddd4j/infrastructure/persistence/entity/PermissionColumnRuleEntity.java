package com.ddd4j.infrastructure.persistence.entity;

import com.feiniaojin.ddd.segmentid.annotation.GeneratedId;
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

    @Transient
    private String entityGroup;

    @Column("target_class")
    private String targetClass;

    @Column("action")
    private String action;

    @Column("excluded_fields")
    private String excludedFields;

    @Column("dept_tree_ids")
    private String deptTreeIds;

    @Id
    @GeneratedId(bizTag = "permission_column")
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
