package com.ddd4j.infrastructure.persistence.entity;

import com.feiniaojin.ddd.segmentid.annotation.GeneratedId;
import lombok.Data;
import org.springframework.data.annotation.*;
import org.springframework.data.relational.core.mapping.Table;

import java.time.LocalDateTime;

@Data
@Table("gen_columns")
public class GenColumnsEntity {

    @Id
    @GeneratedId(bizTag = "gen_columns")
    private Long id;

    private Long infoId;

    private String propColumnKey;

    private String propColumnName;

    private String propColumnType;

    private String propColumnComment;

    private String propJavaEntity;

    private String propJavaType;

    private Long propDictId;

    private Boolean tableVisible;

    private Boolean tableOrder;

    private Boolean tableFilter;

    private Byte tableFilterComponent;

    private Byte tableFilterType;

    private Byte typescriptType;

    private Byte formComponent;

    private Boolean formVisible;

    private Boolean formRequired;

    private String en;

    private String locale;

    private Boolean deleteStatus;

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
