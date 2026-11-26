package com.ddd4j.application.service.permissionColumn.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.io.Serializable;
import java.util.List;

@Data
public class SaveMenuRulesCommand implements Serializable {

    private String targetClass;

    private String action;

    @NotNull
    private String subjectKey;

    @NotNull
    private String version;

    @Valid
    private List<RuleItem> rules;

    @Data
    public static class RuleItem implements Serializable {

        private Long id;

        private List<Long> roleIds;

        private List<Long> deptIds;

        private List<Long> deptTreeIds;

        private List<Long> postIds;

        private List<Long> userIds;

        private List<String> excludedFields;
    }
}
