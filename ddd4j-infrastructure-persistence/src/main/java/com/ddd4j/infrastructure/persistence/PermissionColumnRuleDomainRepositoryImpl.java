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

            // 坐标 (数据类, 动作) + 五类主体 + 黑名单，全部走值对象的字符串入口把关（1972/1973/1974）。
            // 老行（target_class 为空串）在这里就抛 1972：它没有坐标、运行期永不生效，
            // 配置台的"失效规则可删可迁"（序号 12）要的是带容忍的读取路径，不在这一层顺手放宽。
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
        // 黑名单恒写 JSON 数组：空数组 = 一个都不叉 = 全可见（D2），与"没有这行"同结果、不同来源。
        entity.setExcludedFields(writeExcludedFields(basicInfo.excludedFieldNames()));
        // menu_id / entity_group / field_rules 三个老列一概不写：坐标已换成 (数据类, 动作)，
        // field_rules 与 entity_group 在实体上是 @Transient（写 null 会把历史值抹掉）。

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
