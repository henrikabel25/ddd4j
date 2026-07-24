package com.springddd.application.service.permissionRow.dto;

import com.springddd.infrastructure.persistence.entity.PermissionRowEntity;
import org.mapstruct.Mapper;

import java.util.List;

@Mapper(componentModel = "spring")
public interface PermissionRowViewMapStruct {

    PermissionRowView toView(PermissionRowEntity entity);

    List<PermissionRowView> toViews(List<PermissionRowEntity> entities);
}
