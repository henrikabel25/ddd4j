package com.springddd.application.service.permissionRow;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.springddd.application.service.menu.SysMenuQueryService;
import com.springddd.application.service.permissionRow.dto.*;
import com.springddd.domain.permissionRow.exception.PermissionRowRoleIdNullException;
import com.springddd.domain.util.PageResponse;
import com.springddd.infrastructure.persistence.entity.PermissionRowEntity;
import lombok.RequiredArgsConstructor;
import org.springframework.data.r2dbc.core.R2dbcEntityTemplate;
import org.springframework.data.relational.core.query.Criteria;
import org.springframework.data.relational.core.query.Query;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Mono;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class PermissionRowQueryService {

    private static final TypeReference<List<Long>> LONG_LIST = new TypeReference<>() {
    };

    private final R2dbcEntityTemplate r2dbcEntityTemplate;

    private final PermissionRowViewMapStruct mapStruct;

    private final SysMenuQueryService sysMenuQueryService;

    private final ObjectMapper objectMapper;

    /**
     * 授权控制台组合查询：菜单树（含按钮，menuType=3 为叶子）+ 该角色已授权菜单 + 各行范围。读路径直查库。
     */
    public Mono<GrantConsoleView> grantConsole(Long roleId) {
        if (roleId == null) {
            return Mono.error(new PermissionRowRoleIdNullException());
        }
        Mono<List<com.springddd.application.service.menu.dto.SysMenuView>> menuTree = sysMenuQueryService.getMenuTreeWithPermission();

        Mono<Map<Long, PermissionRowScopeView>> scopes = r2dbcEntityTemplate
                .select(PermissionRowEntity.class)
                .matching(Query.query(Criteria.where("role_id").is(roleId).and("delete_status").is(false)))
                .all()
                .collectList()
                .map(rows -> {
                    Map<Long, PermissionRowScopeView> map = new HashMap<>();
                    for (PermissionRowEntity row : rows) {
                        PermissionRowScopeView scope = new PermissionRowScopeView();
                        scope.setDeptIds(readIds(row.getDeptIds()));
                        scope.setDeptTreeIds(readIds(row.getDeptTreeIds()));
                        scope.setPostIds(readIds(row.getPostIds()));
                        scope.setUserIds(readIds(row.getUserIds()));
                        map.put(row.getMenuId(), scope);
                    }
                    return map;
                });

        return Mono.zip(menuTree, scopes).map(tuple -> {
            GrantConsoleView view = new GrantConsoleView();
            view.setMenuTree(tuple.getT1());
            view.setScopes(tuple.getT2());
            view.setCheckedMenuIds(tuple.getT2().keySet().stream().toList());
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
            throw new RuntimeException("Failed to read permission row scope config", ex);
        }
    }


    public Mono<PageResponse<PermissionRowView>> index(PermissionRowPageQuery query) {
        Criteria criteria = Criteria.where("delete_status").is(false);
        if (query.getMenuId() != null) {
            criteria = criteria.and(Criteria.where("menu_id").is(query.getMenuId()));
        }
        if (query.getRoleId() != null) {
            criteria = criteria.and(Criteria.where("role_id").is(query.getRoleId()));
        }
        if (query.getDeptIds() != null && !query.getDeptIds().isEmpty()) {
            criteria = criteria.and(Criteria.where("dept_ids").is(query.getDeptIds()));
        }
        if (query.getPostIds() != null && !query.getPostIds().isEmpty()) {
            criteria = criteria.and(Criteria.where("post_ids").is(query.getPostIds()));
        }
        if (query.getDeptTreeIds() != null && !query.getDeptTreeIds().isEmpty()) {
            criteria = criteria.and(Criteria.where("dept_tree_ids").is(query.getDeptTreeIds()));
        }
        if (query.getUserIds() != null && !query.getUserIds().isEmpty()) {
            criteria = criteria.and(Criteria.where("user_ids").is(query.getUserIds()));
        }
        Query qry = Query.query(criteria)
                .limit(query.getPageSize())
                .offset((long) (query.getPageNum() - 1) * query.getPageSize());
        Mono<List<PermissionRowView>> list = r2dbcEntityTemplate.select(PermissionRowEntity.class).matching(qry).all().collectList().map(mapStruct::toViews);
        Mono<Long> count = r2dbcEntityTemplate.count(Query.query(criteria), PermissionRowEntity.class);
        return Mono.zip(list, count).map(tuple -> new PageResponse<>(tuple.getT1(), tuple.getT2(), query.getPageNum(), query.getPageSize()));
    }

    public Mono<PageResponse<PermissionRowView>> recycle(PermissionRowPageQuery query) {
        Criteria criteria = Criteria.where("delete_status").is(true);
        if (query.getMenuId() != null) {
            criteria = criteria.and(Criteria.where("menu_id").is(query.getMenuId()));
        }
        if (query.getRoleId() != null) {
            criteria = criteria.and(Criteria.where("role_id").is(query.getRoleId()));
        }
        if (query.getDeptIds() != null && !query.getDeptIds().isEmpty()) {
            criteria = criteria.and(Criteria.where("dept_ids").is(query.getDeptIds()));
        }
        if (query.getPostIds() != null && !query.getPostIds().isEmpty()) {
            criteria = criteria.and(Criteria.where("post_ids").is(query.getPostIds()));
        }
        if (query.getDeptTreeIds() != null && !query.getDeptTreeIds().isEmpty()) {
            criteria = criteria.and(Criteria.where("dept_tree_ids").is(query.getDeptTreeIds()));
        }
        if (query.getUserIds() != null && !query.getUserIds().isEmpty()) {
            criteria = criteria.and(Criteria.where("user_ids").is(query.getUserIds()));
        }
        Query qry = Query.query(criteria)
                .limit(query.getPageSize())
                .offset((long) (query.getPageNum() - 1) * query.getPageSize());
        Mono<List<PermissionRowView>> list = r2dbcEntityTemplate.select(PermissionRowEntity.class).matching(qry).all().collectList().map(mapStruct::toViews);
        Mono<Long> count = r2dbcEntityTemplate.count(Query.query(criteria), PermissionRowEntity.class);
        return Mono.zip(list, count).map(tuple -> new PageResponse<>(tuple.getT1(), tuple.getT2(), query.getPageNum(), query.getPageSize()));
    }
}
