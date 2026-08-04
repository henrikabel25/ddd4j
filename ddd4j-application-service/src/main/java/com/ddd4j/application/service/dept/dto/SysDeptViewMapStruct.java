package com.ddd4j.application.service.dept.dto;

import com.ddd4j.infrastructure.persistence.entity.SysDeptEntity;
import org.mapstruct.Mapper;

import java.util.List;

@Mapper(componentModel = "spring")
public interface SysDeptViewMapStruct {

    SysDeptView toView(SysDeptEntity entity);

    List<SysDeptView> toViews(List<SysDeptEntity> entities);
}
