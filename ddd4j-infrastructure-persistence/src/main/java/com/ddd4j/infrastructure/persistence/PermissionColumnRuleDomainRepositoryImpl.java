package com.ddd4j.infrastructure.persistence;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ddd4j.domain.permissionColumn.PermissionColumnRuleBasicInfo;
import com.ddd4j.domain.permissionColumn.PermissionColumnRuleDomain;
import com.ddd4j.domain.permissionColumn.PermissionColumnRuleDomainRepository;
import com.ddd4j.domain.permissionColumn.PermissionColumnRuleId;
import com.ddd4j.infrastructure.persistence.entity.PermissionColumnRuleEntity;
import com.ddd4j.infrastructure.persistence.r2dbc.PermissionColumnRuleRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;
import reactor.core.publisher.Mono;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Repository
@RequiredArgsConstructor
public class PermissionColumnRuleDomainRepositoryImpl implements PermissionColumnRuleDomainRepository {

    private static final TypeReference<List<Long>> LONG_LIST = new TypeReference<>() {
    };

    private static final TypeReference<List<String>> STRING_LIST = new TypeReference<>() {
    };

    private final PermissionColumnRuleRepository repository;

    private final ObjectMapper objectMapper;

    @Override
    public Mono<PermissionColumnRuleDomain> load(PermissionColumnRuleId permissionColumnRuleId) {
        return repository.findById(permissionColumnRuleId.value()).map(e -> {
            PermissionColumnRuleDomain domain = new PermissionColumnRuleDomain();

            domain.setPermissionColumnRuleId(new PermissionColumnRuleId(e.getId()));

            domain.setPermissionColumnRuleBasicInfo(PermissionColumnRuleBasicInfo.of(e.getTargetClass(), e.getAction(),
                    readIds(e.getRoleIds()), readIds(e.getDeptIds()), readIds(e.getDeptTreeIds()),
                    readIds(e.getPostIds()), readIds(e.getUserIds()),
                    readExcludedFields(e.getExcludedFields())));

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
    public Mono<Long> save(PermissionColumnRuleDomain domain) {
        PermissionColumnRuleEntity entity = new PermissionColumnRuleEntity();

        entity.setId(Optional.ofNullable(domain.getPermissionColumnRuleId()).map(PermissionColumnRuleId::value).orElse(null));

        PermissionColumnRuleBasicInfo basicInfo = domain.getPermissionColumnRuleBasicInfo();
        entity.setTargetClass(basicInfo.targetClass());
        entity.setAction(basicInfo.action().name());
        entity.setRoleIds(writeIds(basicInfo.roleIds()));
        entity.setDeptIds(writeIds(basicInfo.deptIds()));
        entity.setDeptTreeIds(writeIds(basicInfo.deptTreeIds()));
        entity.setPostIds(writeIds(basicInfo.postIds()));
        entity.setUserIds(writeIds(basicInfo.userIds()));
        entity.setExcludedFields(writeExcludedFields(basicInfo.excludedFieldNames()));

        entity.setUpdateBy(domain.getUpdateBy());
        entity.setCreateBy(domain.getCreateBy());
        // audit timestamps are written on purpose: null would pin max(update_time) in the
        // stamp at 0, so a full replace of the same count would look unchanged and the
        // lock would miss it. update_time always moves, the way ON UPDATE CURRENT_TIMESTAMP does.
        entity.setCreateTime(domain.getCreateTime() != null ? domain.getCreateTime() : LocalDateTime.now());
        entity.setUpdateTime(LocalDateTime.now());
        entity.setDeleteStatus(domain.getDeleteStatus());
        entity.setVersion(domain.getVersion());

        return repository.save(entity).map(PermissionColumnRuleEntity::getId);
    }

    private List<Long> readIds(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return objectMapper.readValue(json, LONG_LIST);
        } catch (JsonProcessingException ex) {
            throw new RuntimeException("Failed to read permission column rule subjects", ex);
        }
    }

    private String writeIds(List<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return null;
        }
        try {
            return objectMapper.writeValueAsString(ids);
        } catch (JsonProcessingException ex) {
            throw new RuntimeException("Failed to write permission column rule subjects", ex);
        }
    }

    private List<String> readExcludedFields(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return objectMapper.readValue(json, STRING_LIST);
        } catch (JsonProcessingException ex) {
            throw new RuntimeException("Failed to read permission column excluded fields", ex);
        }
    }

    private String writeExcludedFields(List<String> excludedFields) {
        try {
            return objectMapper.writeValueAsString(excludedFields == null ? List.of() : excludedFields);
        } catch (JsonProcessingException ex) {
            throw new RuntimeException("Failed to write permission column excluded fields", ex);
        }
    }
}
