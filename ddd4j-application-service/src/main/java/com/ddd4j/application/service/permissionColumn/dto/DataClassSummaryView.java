package com.ddd4j.application.service.permissionColumn.dto;

import lombok.Data;

import java.io.Serializable;
import java.util.List;

@Data
public class DataClassSummaryView implements Serializable {

    private String targetClass;

    private String simpleName;

    private List<String> pagePaths;

    private boolean known;
}
