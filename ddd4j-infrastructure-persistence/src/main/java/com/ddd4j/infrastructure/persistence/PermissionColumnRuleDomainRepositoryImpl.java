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

    private static final TypeReference<List<PermissionColumnRuleBasicInfo.FieldRule>> FIELD_RULE_LIST = new TypeReference<>() {
    };

    private final PermissionColumnRuleRepository repository;

    private final ObjectMapper objectMapper;

    @Override
    public Mono<PermissionColumnRuleDomain> load(PermissionColumnRuleId permissionColumnRuleId) {
        return repository.findById(permissionColumnRuleId.value()).map(e -> {
            PermissionColumnRuleDomain domain = new PermissionColumnRuleDomain();

            domain.setPermissionColumnRuleId(new PermissionColumnRuleId(e.getId()));

            domain.setPermissionColumnRuleBasicInfo(new PermissionColumnRuleBasicInfo(e.getMenuId(), e.getEntityGroup(),
                    readIds(e.getRoleIds()), readIds(e.getDeptIds()), readIds(e.getPostIds()), readIds(e.getUserIds()),
                    readFieldRules(e.getFieldRules())));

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

        entity.setMenuId(domain.getPermissionColumnRuleBasicInfo().menuId());
        // entity_group 必须显式写值：列是 NOT NULL DEFAULT ''，一旦留空会被运行期解析当"未配组/孤儿组"忽略
        // （ColumnScopeResolver.buildPageCache），规则存了却不生效、不报错、不剔列 —— 静默失效。
        // 值对象已拒绝空白/畸形组名，故这里取到的必是非空组；也不能写 NULL（MySQL 直接 ERROR 1048）。
        entity.setEntityGroup(domain.getPermissionColumnRuleBasicInfo().entityGroup());
        entity.setRoleIds(writeIds(domain.getPermissionColumnRuleBasicInfo().roleIds()));
        entity.setDeptIds(writeIds(domain.getPermissionColumnRuleBasicInfo().deptIds()));
        entity.setPostIds(writeIds(domain.getPermissionColumnRuleBasicInfo().postIds()));
        entity.setUserIds(writeIds(domain.getPermissionColumnRuleBasicInfo().userIds()));
        entity.setFieldRules(writeFieldRules(domain.getPermissionColumnRuleBasicInfo().fieldRules()));

        entity.setUpdateBy(domain.getUpdateBy());
        entity.setCreateBy(domain.getCreateBy());
        // 审计时间显式落值：模板默认写法会把 null 审计时间写库，导致版本戳第三位（max(update_time)）
        // 恒为 0、同数量全量替换后戳值不变，乐观锁漏判。update_time 恒取当前时间（与 ON UPDATE 语义一致）。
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

    private List<PermissionColumnRuleBasicInfo.FieldRule> readFieldRules(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return objectMapper.readValue(json, FIELD_RULE_LIST);
        } catch (JsonProcessingException ex) {
            throw new RuntimeException("Failed to read permission column field rules", ex);
        }
    }

    /**
     * 字段白名单始终落 JSON 数组（空数组 = 无任何可见字段），与主体列的空=NULL 语义区分。
     */
    private String writeFieldRules(List<PermissionColumnRuleBasicInfo.FieldRule> fieldRules) {
        try {
            return objectMapper.writeValueAsString(fieldRules == null ? List.of() : fieldRules);
        } catch (JsonProcessingException ex) {
            throw new RuntimeException("Failed to write permission column field rules", ex);
        }
    }
}
