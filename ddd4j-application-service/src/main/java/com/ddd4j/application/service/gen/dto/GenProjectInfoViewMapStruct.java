package com.ddd4j.application.service.gen.dto;

import com.ddd4j.infrastructure.persistence.entity.GenProjectInfoEntity;
import org.mapstruct.Mapper;

import java.util.List;

@Mapper(componentModel = "spring")
public interface GenProjectInfoViewMapStruct {

    GenProjectInfoView toView(GenProjectInfoEntity entity);

    List<GenProjectInfoView> toViews(List<GenProjectInfoEntity> entities);
}
