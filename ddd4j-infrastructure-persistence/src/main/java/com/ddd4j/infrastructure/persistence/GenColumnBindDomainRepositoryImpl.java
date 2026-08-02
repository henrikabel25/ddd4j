package com.ddd4j.infrastructure.persistence;

import com.ddd4j.domain.gen.*;
import com.ddd4j.infrastructure.persistence.entity.GenColumnBindEntity;
import com.ddd4j.infrastructure.persistence.r2dbc.GenColumnBindRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;
import reactor.core.publisher.Mono;

import java.util.Optional;

@Repository
@RequiredArgsConstructor
public class GenColumnBindDomainRepositoryImpl implements GenColumnBindDomainRepository {

    private final GenColumnBindRepository genColumnBindRepository;

    @Override
    public Mono<GenColumnBindDomain> load(ColumnBindId aggregateRootId) {
        return genColumnBindRepository.findById(aggregateRootId.value()).map(e -> {
            GenColumnBindDomain genColumnBindDomain = new GenColumnBindDomain();
            genColumnBindDomain.setBindId(new ColumnBindId(e.getId()));

            GenColumnBindBasicInfo basicInfo = new GenColumnBindBasicInfo(e.getColumnType(), e.getEntityType(), e.getComponentType(), e.getTypescriptType());
            genColumnBindDomain.setBasicInfo(basicInfo);

            genColumnBindDomain.setDeleteStatus(e.getDeleteStatus());
            genColumnBindDomain.setCreateBy(e.getCreateBy());
            genColumnBindDomain.setCreateTime(e.getCreateTime());
            genColumnBindDomain.setUpdateBy(e.getUpdateBy());
            genColumnBindDomain.setUpdateTime(e.getUpdateTime());
            genColumnBindDomain.setVersion(e.getVersion());

            return genColumnBindDomain;
        });
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Mono<Long> save(GenColumnBindDomain aggregateRoot) {
        GenColumnBindEntity entity = new GenColumnBindEntity();
        entity.setId(Optional.ofNullable(aggregateRoot.getBindId()).map(ColumnBindId::value).orElse(null));

        GenColumnBindBasicInfo basicInfo = aggregateRoot.getBasicInfo();
        entity.setColumnType(basicInfo.columnType());
        entity.setEntityType(basicInfo.entityType());
        entity.setComponentType(basicInfo.componentType());
        entity.setTypescriptType(basicInfo.typescriptType());

        entity.setDeleteStatus(aggregateRoot.getDeleteStatus());
        entity.setCreateBy(aggregateRoot.getCreateBy());
        entity.setCreateTime(aggregateRoot.getCreateTime());
        entity.setUpdateBy(aggregateRoot.getUpdateBy());
        entity.setUpdateTime(aggregateRoot.getUpdateTime());
        entity.setVersion(aggregateRoot.getVersion());

        return genColumnBindRepository.save(entity).map(GenColumnBindEntity::getId);
    }
}
