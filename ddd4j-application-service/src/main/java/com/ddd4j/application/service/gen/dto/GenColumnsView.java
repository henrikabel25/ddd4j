package com.ddd4j.application.service.gen.dto;

import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class GenColumnsView implements Serializable {

    @JsonSerialize(using = ToStringSerializer.class)
    private Long id;

    @JsonSerialize(using = ToStringSerializer.class)
    private Long infoId;

    private String propColumnKey;

    private String propColumnName;

    private String propColumnType;

    private String propColumnComment;

    private String propJavaEntity;

    private String propJavaType;

    @JsonSerialize(using = ToStringSerializer.class)
    private Long propDictId;

    private String propDictStr;

    private Boolean tableVisible;

    private Boolean tableOrder;

    private Boolean tableFilter;

    private Byte tableFilterComponent;

    private Byte tableFilterType;

    private Byte typescriptType;

    private Byte formComponent;

    private String tableFilterComponentStr;

    private String tableFilterTypeStr;

    private String typescriptTypeStr;

    private String formComponentStr;

    private Boolean formVisible;

    private Boolean formRequired;

    private String en;

    private String locale;

    public GenColumnsView(String propColumnKey, String propColumnName, String propColumnType, String propColumnComment) {
        this.propColumnKey = propColumnKey;
        this.propColumnName = propColumnName;
        this.propColumnType = propColumnType;
        this.propColumnComment = propColumnComment;
    }
}
