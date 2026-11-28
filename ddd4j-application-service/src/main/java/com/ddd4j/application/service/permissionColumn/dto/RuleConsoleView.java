package com.ddd4j.application.service.permissionColumn.dto;

import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import lombok.Data;

import java.io.Serializable;
import java.util.List;

@Data
public class RuleConsoleView implements Serializable {

    private String targetClass;

    private String simpleName;

    private boolean known;

    private boolean owner;

    private List<String> pagePaths;

    private List<FieldCandidateView> candidates;

    private List<String> structFields;

    private List<String> requiredFields;

    private List<String> lockedFields;

    private int hiddenFieldCount;

    private List<ActionConsole> actions;

    @Data
    public static class ActionConsole implements Serializable {

        private String action;

        private List<RuleItem> rules;
    }

    @Data
    public static class FieldCandidateView implements Serializable {

        private String key;

        private String label;
    }

    @Data
    public static class RuleItem implements Serializable {

        @JsonSerialize(using = ToStringSerializer.class)
        private Long id;

        private String subjectKey;

        private String version;

        private List<Long> roleIds;

        private List<Long> deptIds;

        private List<Long> deptTreeIds;

        private List<Long> postIds;

        private List<Long> userIds;

        private List<String> excludedFields;
    }
}
