package com.ddd4j.application.service.testUser.dto;

import lombok.Data;
import lombok.experimental.FieldNameConstants;
import java.io.Serializable;
import java.math.BigDecimal;

@Data
@FieldNameConstants
public class TestUserQuery implements Serializable {

    private String columnName;

    private String columnCode;

    private String columnType;

    private Integer columnLength;

    private Integer columnPrecision;

    private Long id;

    private Integer columnScale;

    private Boolean isRequired;

    private String defaultValue;

    private String columnComment;

    private Integer sortOrder;

    private Boolean isVisible;

    private BigDecimal amount;

    private String username;

    private Boolean deleteStatus;

}
