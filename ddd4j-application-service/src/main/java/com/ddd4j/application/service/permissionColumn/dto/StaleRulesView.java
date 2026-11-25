package com.ddd4j.application.service.permissionColumn.dto;

import lombok.Data;
import java.io.Serializable;

@Data
public class StaleRulesView implements Serializable {
    private String targetClass;  // 失效的数据类全限定名
    private Long ruleCount;      // 关联的规则数量（按 target_class 分组计数）
}
