package com.ddd4j.infrastructure.persistence.entity;

import com.ddd4j.domain.util.IdGenerate;
import lombok.Data;
import org.springframework.data.annotation.*;
import org.springframework.data.relational.core.mapping.Column;
import org.springframework.data.relational.core.mapping.Table;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@Table("test_user")
public class TestUserEntity {

    @Column("column_name")
    private String columnName;

    @Column("column_code")
    private String columnCode;

    @Column("column_type")
    private String columnType;

    @Column("column_length")
    private Integer columnLength;

    @Column("column_precision")
    private Integer columnPrecision;

    @Id
    @IdGenerate
    @Column("id")
    private Long id;

    @Column("column_scale")
    private Integer columnScale;

    @Column("is_required")
    private Boolean isRequired;

    @Column("default_value")
    private String defaultValue;

    @Column("column_comment")
    private String columnComment;

    @Column("sort_order")
    private Integer sortOrder;

    @Column("is_visible")
    private Boolean isVisible;

    @Column("amount")
    private BigDecimal amount;

    @CreatedDate
    @Column("create_time")
    private LocalDateTime createTime;

    @LastModifiedDate
    @Column("update_time")
    private LocalDateTime updateTime;

    @CreatedBy
    @Column("create_by")
    private String createBy;

    @LastModifiedBy
    @Column("update_by")
    private String updateBy;

    @Column("username")
    private String username;

    @Column("delete_status")
    private Boolean deleteStatus;

    @Version
    @Column("version")
    private Integer version;

}
