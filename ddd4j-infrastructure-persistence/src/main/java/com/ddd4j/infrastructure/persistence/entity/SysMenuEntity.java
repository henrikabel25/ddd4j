package com.ddd4j.infrastructure.persistence.entity;

import com.feiniaojin.ddd.segmentid.annotation.GeneratedId;
import lombok.Data;
import org.springframework.data.annotation.*;
import org.springframework.data.relational.core.mapping.Table;

import java.time.LocalDateTime;

@Data
@Table("sys_menu")
public class SysMenuEntity {

    @Id
    @GeneratedId(bizTag = "sys_menu")
    private Long id;

    private Long parentId;

    private String name;

    private String path;

    private String component;

    private String api;

    private String redirect;

    private String permission;

    private Integer sortOrder;

    private String title;

    private Boolean affixTab;

    private Boolean noBasicLayout;

    private String icon;

    private Integer menuType;

    private Boolean visible;

    private Boolean embedded;

    private Boolean menuStatus;

    private Long deptId;

    private Boolean deleteStatus;

    private String treePath;

    private Integer depth;

    @CreatedBy
    private String createBy;

    @CreatedDate
    private LocalDateTime createTime;

    @LastModifiedBy
    private String updateBy;

    @LastModifiedDate
    private LocalDateTime updateTime;

    @Version
    private Integer version;
}
