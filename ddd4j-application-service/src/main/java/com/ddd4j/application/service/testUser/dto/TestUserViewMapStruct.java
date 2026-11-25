package com.ddd4j.application.service.testUser.dto;

import com.ddd4j.infrastructure.persistence.entity.TestUserEntity;
import org.mapstruct.Mapper;

import java.util.List;

@Mapper(componentModel = "spring")
public interface TestUserViewMapStruct {

    TestUserView toView(TestUserEntity entity);

    List<TestUserView> toViews(List<TestUserEntity> entities);
}
