package com.ddd4j.application.service.permissionColumn;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ddd4j.application.service.permissionColumn.dto.*;
import com.ddd4j.domain.permissionColumn.PermissionColumnRuleBasicInfo;
import com.ddd4j.domain.permissionColumn.exception.PermissionColumnMenuIdNullException;
import com.ddd4j.domain.util.PageResponse;
import com.ddd4j.infrastructure.persistence.entity.PermissionColumnRuleEntity;
import lombok.RequiredArgsConstructor;
import org.springframework.data.r2dbc.core.R2dbcEntityTemplate;
import org.springframework.data.relational.core.query.Criteria;
import org.springframework.data.relational.core.query.Query;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Mono;

import java.util.List;

@Service
@RequiredArgsConstructor
public class PermissionColumnRuleQueryService {

    private static final TypeReference<List<Long>> LONG_LIST = new TypeReference<>() {
    };

    private static final TypeReference<List<PermissionColumnRuleBasicInfo.FieldRule>> FIELD_RULE_LIST = new TypeReference<>() {
    };

    private final R2dbcEntityTemplate r2dbcEntityTemplate;

    private final PermissionColumnRuleViewMapStruct mapStruct;

    private final ObjectMapper objectMapper;

    /**
     * 规则控制台组合查询：该按钮的既有规则列表（JSON 列已解析为集合）
     * + 规则集合版本戳（乐观锁，saveByMenu 须原样回传）。读路径直查库。
     */
    public Mono<RuleConsoleView> ruleConsole(Long menuId) {
        if (menuId == null) {
            return Mono.error(new PermissionColumnMenuIdNullException());
        }
        return r2dbcEntityTemplate
                .select(PermissionColumnRuleEntity.class)
                .matching(Query.query(Criteria.where("menu_id").is(menuId).and("delete_status").is(false)))
                .all()
                .collectList()
                .map(rows -> {
                    RuleConsoleView view = new RuleConsoleView();
                    view.setMenuId(menuId);
                    view.setRules(rows.stream().map(row -> {
                        RuleConsoleView.RuleItem item = new RuleConsoleView.RuleItem();
                        item.setId(row.getId());
                        item.setRoleIds(readIds(row.getRoleIds()));
                        item.setDeptIds(readIds(row.getDeptIds()));
                        item.setPostIds(readIds(row.getPostIds()));
                        item.setUserIds(readIds(row.getUserIds()));
                        item.setFieldRules(readFieldRules(row.getFieldRules()));
                        return item;
                    }).toList());
                    view.setVersion(RuleVersionStamp.of(rows));
                    return view;
                });
    }

    private List<Long> readIds(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return objectMapper.readValue(json, LONG_LIST);
        } catch (Exception ex) {
            throw new RuntimeException("Failed to read permission column rule subjects", ex);
        }
    }

    private List<PermissionColumnRuleBasicInfo.FieldRule> readFieldRules(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return objectMapper.readValue(json, FIELD_RULE_LIST);
        } catch (Exception ex) {
            throw new RuntimeException("Failed to read permission column field rules", ex);
        }
    }

    public Mono<PageResponse<PermissionColumnRuleView>> index(PermissionColumnRulePageQuery query) {
        Criteria criteria = Criteria.where("delete_status").is(false);
        if (query.getRoleIds() != null && !query.getRoleIds().isEmpty()) {
            criteria = criteria.and(Criteria.where("role_ids").is(query.getRoleIds()));
        }
        if (query.getMenuId() != null) {
            criteria = criteria.and(Criteria.where("menu_id").is(query.getMenuId()));
        }
        if (query.getDeptIds() != null && !query.getDeptIds().isEmpty()) {
            criteria = criteria.and(Criteria.where("dept_ids").is(query.getDeptIds()));
        }
        if (query.getPostIds() != null && !query.getPostIds().isEmpty()) {
            criteria = criteria.and(Criteria.where("post_ids").is(query.getPostIds()));
        }
        if (query.getUserIds() != null && !query.getUserIds().isEmpty()) {
            criteria = criteria.and(Criteria.where("user_ids").is(query.getUserIds()));
        }
        if (query.getFieldRules() != null && !query.getFieldRules().isEmpty()) {
            criteria = criteria.and(Criteria.where("field_rules").is(query.getFieldRules()));
        }
        Query qry = Query.query(criteria)
                .limit(query.getPageSize())
                .offset((long) (query.getPageNum() - 1) * query.getPageSize());
        Mono<List<PermissionColumnRuleView>> list = r2dbcEntityTemplate.select(PermissionColumnRuleEntity.class).matching(qry).all().collectList().map(mapStruct::toViews);
        Mono<Long> count = r2dbcEntityTemplate.count(Query.query(criteria), PermissionColumnRuleEntity.class);
        return Mono.zip(list, count).map(tuple -> new PageResponse<>(tuple.getT1(), tuple.getT2(), query.getPageNum(), query.getPageSize()));
    }

    public Mono<PageResponse<PermissionColumnRuleView>> recycle(PermissionColumnRulePageQuery query) {
        Criteria criteria = Criteria.where("delete_status").is(true);
        if (query.getRoleIds() != null && !query.getRoleIds().isEmpty()) {
            criteria = criteria.and(Criteria.where("role_ids").is(query.getRoleIds()));
        }
        if (query.getMenuId() != null) {
            criteria = criteria.and(Criteria.where("menu_id").is(query.getMenuId()));
        }
        if (query.getDeptIds() != null && !query.getDeptIds().isEmpty()) {
            criteria = criteria.and(Criteria.where("dept_ids").is(query.getDeptIds()));
        }
        if (query.getPostIds() != null && !query.getPostIds().isEmpty()) {
            criteria = criteria.and(Criteria.where("post_ids").is(query.getPostIds()));
        }
        if (query.getUserIds() != null && !query.getUserIds().isEmpty()) {
            criteria = criteria.and(Criteria.where("user_ids").is(query.getUserIds()));
        }
        if (query.getFieldRules() != null && !query.getFieldRules().isEmpty()) {
            criteria = criteria.and(Criteria.where("field_rules").is(query.getFieldRules()));
        }
        Query qry = Query.query(criteria)
                .limit(query.getPageSize())
                .offset((long) (query.getPageNum() - 1) * query.getPageSize());
        Mono<List<PermissionColumnRuleView>> list = r2dbcEntityTemplate.select(PermissionColumnRuleEntity.class).matching(qry).all().collectList().map(mapStruct::toViews);
        Mono<Long> count = r2dbcEntityTemplate.count(Query.query(criteria), PermissionColumnRuleEntity.class);
        return Mono.zip(list, count).map(tuple -> new PageResponse<>(tuple.getT1(), tuple.getT2(), query.getPageNum(), query.getPageSize()));
    }
}
