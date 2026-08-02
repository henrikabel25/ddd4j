package com.ddd4j.application.service.gen.dto;

import lombok.Data;

import java.io.Serializable;

@Data
public class GenAggregateCommand implements Serializable {

    private Long id;

    private Long infoId;

    private String objectName;

    private String objectValue;

    private Byte objectType;

    private Boolean hasCreated;
}
