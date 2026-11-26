package com.ddd4j.application.service.permissionColumn.dto;

import lombok.Data;
import java.io.Serializable;

@Data
public class StaleRulesView implements Serializable {
    private String targetClass;
    private Long ruleCount;
}
