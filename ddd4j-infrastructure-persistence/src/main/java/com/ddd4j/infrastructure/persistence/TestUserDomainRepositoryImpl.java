package com.ddd4j.infrastructure.persistence;

import com.ddd4j.domain.testUser.*;
import com.ddd4j.infrastructure.persistence.entity.TestUserEntity;
import com.ddd4j.infrastructure.persistence.r2dbc.TestUserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;
import reactor.core.publisher.Mono;

import java.util.Optional;

@Repository
@RequiredArgsConstructor
public class TestUserDomainRepositoryImpl implements TestUserDomainRepository {

    private final TestUserRepository repository;

    @Override
    public Mono<TestUserDomain> load(TestUserId testUserId) {
        return repository.findById(testUserId.value()).map(e -> {
            TestUserDomain domain = new TestUserDomain();

            domain.setTestUserId(new TestUserId(e.getId()));

            domain.setTestUserInfo(new TestUserInfo(e.getUsername()));
            domain.setTestUserColumn(new TestUserColumn(e.getColumnName(), e.getColumnCode(), e.getColumnType(), e.getColumnComment(), e.getColumnLength()));
            domain.setTestUserExtendInfo(new TestUserExtendInfo(e.getIsVisible(), e.getAmount(), e.getSortOrder(), e.getDefaultValue(), e.getIsRequired(), e.getColumnScale(), e.getColumnPrecision()));

            domain.setCreateTime(e.getCreateTime());
            domain.setUpdateTime(e.getUpdateTime());
            domain.setCreateBy(e.getCreateBy());
            domain.setUpdateBy(e.getUpdateBy());
            domain.setDeleteStatus(e.getDeleteStatus());
            domain.setVersion(e.getVersion());

            return domain;
        });
    }

    @Override
    public Mono<Long> save(TestUserDomain domain) {
        TestUserEntity entity = new TestUserEntity();

        entity.setId(Optional.ofNullable(domain.getTestUserId()).map(TestUserId::value).orElse(null));

        entity.setUsername(domain.getTestUserInfo().username());
        entity.setColumnName(domain.getTestUserColumn().columnName());
        entity.setColumnCode(domain.getTestUserColumn().columnCode());
        entity.setColumnType(domain.getTestUserColumn().columnType());
        entity.setColumnComment(domain.getTestUserColumn().columnComment());
        entity.setColumnLength(domain.getTestUserColumn().columnLength());
        entity.setIsVisible(domain.getTestUserExtendInfo().isVisible());
        entity.setAmount(domain.getTestUserExtendInfo().amount());
        entity.setSortOrder(domain.getTestUserExtendInfo().sortOrder());
        entity.setDefaultValue(domain.getTestUserExtendInfo().defaultValue());
        entity.setIsRequired(domain.getTestUserExtendInfo().isRequired());
        entity.setColumnScale(domain.getTestUserExtendInfo().columnScale());
        entity.setColumnPrecision(domain.getTestUserExtendInfo().columnPrecision());

        entity.setCreateTime(domain.getCreateTime());
        entity.setUpdateTime(domain.getUpdateTime());
        entity.setCreateBy(domain.getCreateBy());
        entity.setUpdateBy(domain.getUpdateBy());
        entity.setDeleteStatus(domain.getDeleteStatus());
        entity.setVersion(domain.getVersion());

        return repository.save(entity).map(TestUserEntity::getId);
    }
}
