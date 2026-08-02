package com.ddd4j.application.service.gen.dto;

import com.ddd4j.infrastructure.persistence.entity.GenColumnsEntity;
import org.mapstruct.Mapper;

import java.util.List;

@Mapper(componentModel = "spring")
public interface GenColumnsViewMapStruct {

    GenColumnsView toView(GenColumnsEntity entity);

    List<GenColumnsView> toViews(List<GenColumnsEntity> entities);
}
