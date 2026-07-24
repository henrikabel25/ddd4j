package com.springddd.infrastructure.persistence;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.springddd.domain.permissionRow.PermissionRowBasicInfo;
import com.springddd.domain.permissionRow.PermissionRowDomain;
import com.springddd.domain.permissionRow.PermissionRowDomainRepository;
import com.springddd.domain.permissionRow.PermissionRowId;
import com.springddd.infrastructure.persistence.entity.PermissionRowEntity;
import com.springddd.infrastructure.persistence.r2dbc.PermissionRowRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;
import reactor.core.publisher.Mono;

import java.util.List;
import java.util.Optional;

@Repository
@RequiredArgsConstructor
public class PermissionRowDomainRepositoryImpl implements PermissionRowDomainRepository {

    private static final TypeReference<List<Long>> LONG_LIST = new TypeReference<>() {
    };

    private final PermissionRowRepository repository;

    private final ObjectMapper objectMapper;

    @Override
    public Mono<PermissionRowDomain> load(PermissionRowId permissionRowId) {
        return repository.findById(permissionRowId.value()).map(e -> {
            PermissionRowDomain domain = new PermissionRowDomain();

            domain.setPermissionRowId(new PermissionRowId(e.getId()));

            domain.setPermissionRowBasicInfo(new PermissionRowBasicInfo(e.getRoleId(), e.getMenuId(),
                    readIds(e.getDeptIds()), readIds(e.getDeptTreeIds()), readIds(e.getPostIds()), readIds(e.getUserIds())));

            domain.setUpdateBy(e.getUpdateBy());
            domain.setCreateBy(e.getCreateBy());
            domain.setCreateTime(e.getCreateTime());
            domain.setUpdateTime(e.getUpdateTime());
            domain.setDeleteStatus(e.getDeleteStatus());
            domain.setVersion(e.getVersion());

            return domain;
        });
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Mono<Long> save(PermissionRowDomain domain) {
        PermissionRowEntity entity = new PermissionRowEntity();

        entity.setId(Optional.ofNullable(domain.getPermissionRowId()).map(PermissionRowId::value).orElse(null));

        entity.setRoleId(domain.getPermissionRowBasicInfo().roleId());
        entity.setMenuId(domain.getPermissionRowBasicInfo().menuId());
        entity.setDeptIds(writeIds(domain.getPermissionRowBasicInfo().deptIds()));
        entity.setDeptTreeIds(writeIds(domain.getPermissionRowBasicInfo().deptTreeIds()));
        entity.setPostIds(writeIds(domain.getPermissionRowBasicInfo().postIds()));
        entity.setUserIds(writeIds(domain.getPermissionRowBasicInfo().userIds()));

        entity.setUpdateBy(domain.getUpdateBy());
        entity.setCreateBy(domain.getCreateBy());
        entity.setCreateTime(domain.getCreateTime());
        entity.setUpdateTime(domain.getUpdateTime());
        entity.setDeleteStatus(domain.getDeleteStatus());
        entity.setVersion(domain.getVersion());

        return repository.save(entity).map(PermissionRowEntity::getId);
    }

    private List<Long> readIds(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return objectMapper.readValue(json, LONG_LIST);
        } catch (JsonProcessingException ex) {
            throw new RuntimeException("Failed to read permission row scope config", ex);
        }
    }

    private String writeIds(List<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return null;
        }
        try {
            return objectMapper.writeValueAsString(ids);
        } catch (JsonProcessingException ex) {
            throw new RuntimeException("Failed to write permission row scope config", ex);
        }
    }
}
