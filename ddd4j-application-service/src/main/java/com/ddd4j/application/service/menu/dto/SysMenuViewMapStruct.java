package com.ddd4j.application.service.menu.dto;

import com.ddd4j.infrastructure.persistence.entity.SysMenuEntity;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

import java.util.List;

@Mapper(componentModel = "spring")
public interface SysMenuViewMapStruct {

    @Mapping(source = "sortOrder", target = "meta.order")
    @Mapping(source = "title", target = "meta.title")
    @Mapping(source = "affixTab", target = "meta.affixTab")
    @Mapping(source = "noBasicLayout", target = "meta.noBasicLayout")
    @Mapping(source = "icon", target = "meta.icon")
    SysMenuView toView(SysMenuEntity entity);

    List<SysMenuView> toViewList(List<SysMenuEntity> entities);
}
