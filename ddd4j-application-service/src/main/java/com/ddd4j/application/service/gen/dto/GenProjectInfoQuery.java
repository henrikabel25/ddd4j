package com.ddd4j.application.service.gen.dto;

import lombok.Data;
import lombok.experimental.FieldNameConstants;

import java.io.Serializable;

@Data
@FieldNameConstants
public class GenProjectInfoQuery implements Serializable {

    private Long id;

    private String tableName;

    private String packageName;

    private String className;

    private String moduleName;

    private String projectName;

    private String requestName;

    private String createBy;

    private Boolean deleteStatus;
}
