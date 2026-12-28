package com.ddd4j.infrastructure.persistence.entity;

import com.feiniaojin.ddd.segmentid.annotation.GeneratedId;
import lombok.Data;
import org.springframework.data.annotation.*;
import org.springframework.data.relational.core.mapping.Column;
import org.springframework.data.relational.core.mapping.Table;

import java.time.LocalDateTime;

@Data
@Table("permission_row")
public class PermissionRowEntity {

    @Column("menu_id")
    private Long menuId;

    @Column("role_id")
    private Long roleId;

    @Column("dept_ids")
    private String deptIds;

    @Column("post_ids")
    private String postIds;

    @Column("dept_tree_ids")
    private String deptTreeIds;

    @Id
    @GeneratedId(bizTag = "permission_row")
    @Column("id")
    private Long id;

    @Column("user_ids")
    private String userIds;

    @LastModifiedBy
    @Column("update_by")
    private String updateBy;

    @CreatedBy
    @Column("create_by")
    private String createBy;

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
