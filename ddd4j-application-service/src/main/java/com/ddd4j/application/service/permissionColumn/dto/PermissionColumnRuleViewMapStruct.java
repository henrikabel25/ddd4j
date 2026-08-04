package com.ddd4j.application.service.permissionColumn.dto;

import com.ddd4j.infrastructure.persistence.entity.PermissionColumnRuleEntity;
import org.mapstruct.Mapper;

import java.util.List;

@Mapper(componentModel = "spring")
public interface PermissionColumnRuleViewMapStruct {

    PermissionColumnRuleView toView(PermissionColumnRuleEntity entity);

    List<PermissionColumnRuleView> toViews(List<PermissionColumnRuleEntity> entities);
}
