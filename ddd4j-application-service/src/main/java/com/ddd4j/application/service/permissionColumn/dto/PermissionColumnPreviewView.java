package com.ddd4j.application.service.permissionColumn.dto;

import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import lombok.Data;

import java.io.Serializable;
import java.util.List;

@Data
public class PermissionColumnPreviewView implements Serializable {

    @JsonSerialize(using = ToStringSerializer.class)
    private Long userId;

    private String username;

    private Boolean admin;

    /**
     * Portrait of the previewed user: role names, direct department (arrays even for one),
     * post names. Returned even when admin=true.
     */
    private Subjects subjects;

    private List<Item> items;

    @Data
    public static class Subjects implements Serializable {

        private List<String> roleNames;

        private List<String> deptNames;

        private List<String> postNames;
    }

    @Data
    public static class Item implements Serializable {

        private String targetClass;

        private String action;

        private Boolean exempt;

        private List<Hit> hits;

        private List<String> mergedExcluded;
    }

    @Data
    public static class Hit implements Serializable {

        @JsonSerialize(using = ToStringSerializer.class)
        private Long ruleId;

        private List<String> reasons;

        private List<String> excludedFields;
    }
}
