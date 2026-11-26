package com.ddd4j.application.service.permissionColumn.dto;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.io.Serializable;

@Data
public class PermissionColumnPreviewQuery implements Serializable {

    @NotNull
    private Long userId;

    private String targetClass;
}
