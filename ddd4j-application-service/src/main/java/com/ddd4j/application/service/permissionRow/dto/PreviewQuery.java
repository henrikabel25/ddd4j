package com.ddd4j.application.service.permissionRow.dto;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

@Data
public class PreviewQuery {

    @NotNull
    private Long userId;

    private Long menuId;

    private String targetClass;
}
