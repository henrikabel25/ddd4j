package com.ddd4j.application.service.gen.dto;

import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import lombok.Data;

import java.io.Serializable;

@Data
public class GenProjectInfoView implements Serializable {

    @JsonSerialize(using = ToStringSerializer.class)
    private Long id;

    private String tableName;

    private String packageName;

    private String className;

    private String moduleName;

    private String projectName;

    private String requestName;
}
