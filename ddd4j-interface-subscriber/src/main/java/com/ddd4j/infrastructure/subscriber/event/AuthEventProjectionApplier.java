package com.ddd4j.infrastructure.subscriber.event;

import com.ddd4j.domain.DomainEvent;
import com.ddd4j.domain.EventTypeMapping;
import com.ddd4j.domain.datasource.DataSourceRoute;
import com.ddd4j.domain.event.ActionDomainEvent;
import com.ddd4j.domain.event.EventSourcingException;
import com.ddd4j.domain.event.EventTable;
import com.ddd4j.domain.menu.event.SysMenuEvent;
import com.ddd4j.domain.permissionColumn.event.PermissionColumnRuleEvent;
import com.ddd4j.domain.permissionRow.event.PermissionRowEvent;
import com.ddd4j.domain.permissionRow.event.PermissionScopeEvent;
import com.ddd4j.domain.role.event.SysRoleEvent;
import com.ddd4j.domain.user.event.SysUserEvent;
import com.ddd4j.domain.user.event.SysUserPostEvent;
import com.ddd4j.domain.user.event.SysUserRoleEvent;
import com.ddd4j.infrastructure.persistence.entity.event.EventSourcingJson;
import com.ddd4j.infrastructure.persistence.entity.event.StoredEventEntity;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.data.r2dbc.core.R2dbcEntityTemplate;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.ReactiveTransactionManager;
import org.springframework.transaction.reactive.TransactionalOperator;
import reactor.core.publisher.Mono;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

@Component
@RequiredArgsConstructor
public class AuthEventProjectionApplier {

    private static final Set<String> TABLES = Set.of(
            EventTable.SYS_USER.businessTable(),
            EventTable.SYS_USER_ROLE.businessTable(),
            EventTable.SYS_USER_POST.businessTable(),
            EventTable.SYS_ROLE.businessTable(),
            EventTable.SYS_MENU.businessTable(),
            EventTable.PERMISSION_ROW.businessTable(),
            EventTable.PERMISSION_SCOPE.businessTable(),
            EventTable.PERMISSION_COLUMN.businessTable()
    );

    private final R2dbcEntityTemplate r2dbcEntityTemplate;

    private final ReactiveTransactionManager transactionManager;

    private final ObjectMapper objectMapper;

    public Mono<ApplyResult> apply(String businessTable, StoredEventEntity entity) {
        if (!TABLES.contains(businessTable)) {
            return Mono.just(ApplyResult.unsupported("unknown table " + businessTable));
        }
        LocalDateTime now = LocalDateTime.now();
        String actor = entity.getCreateBy() != null && !entity.getCreateBy().isBlank()
                ? entity.getCreateBy() : "system";
        LocalDateTime eventTime = entity.getEventTime() != null ? entity.getEventTime()
                : entity.getCreateTime() != null ? entity.getCreateTime() : now;
        LocalDateTime createTime = entity.getCreateTime() != null ? entity.getCreateTime() : eventTime;
        return DataSourceRoute.read(Mono.defer(() -> applyOnce(businessTable, entity.getEventType(),
                        entity.getEventData(), actor, eventTime, createTime))
                .as(TransactionalOperator.create(transactionManager)::transactional));
    }

    private Mono<ApplyResult> applyOnce(String businessTable, String eventType, String eventData,
                                        String actor, LocalDateTime eventTime, LocalDateTime createTime) {
        Class<? extends DomainEvent> eventClass = EventTypeMapping.getEventTypeClass(eventType);
        if (eventClass == null) {
            return Mono.just(ApplyResult.unsupported("unknown event type " + eventType));
        }
        DomainEvent decoded;
        try {
            decoded = EventSourcingJson.toObject(eventData, eventClass);
        } catch (EventSourcingException exception) {
            return Mono.just(ApplyResult.invalidData(exception.getMessage()));
        }
        if (!(decoded instanceof ActionDomainEvent event)) {
            return Mono.just(ApplyResult.unsupported("unsupported event type " + eventType));
        }
        String action = event.getAction();
        if (action == null) {
            return Mono.just(ApplyResult.invalidData("missing action"));
        }
        try {
            return switch (businessTable) {
                case "sys_user" -> applyUser((SysUserEvent) event, action, actor, eventTime, createTime);
                case "sys_role" -> applyRole((SysRoleEvent) event, action, actor, eventTime, createTime);
                case "sys_menu" -> applyMenu((SysMenuEvent) event, action, actor, eventTime, createTime);
                case "sys_user_role" -> applyUserRole((SysUserRoleEvent) event, action, actor, eventTime, createTime);
                case "sys_user_post" -> applyUserPost((SysUserPostEvent) event, action, actor, eventTime, createTime);
                case "permission_row" -> applyPermissionRow((PermissionRowEvent) event, action, actor, eventTime, createTime);
                case "permission_scope" -> applyPermissionScope((PermissionScopeEvent) event, action, actor, eventTime, createTime);
                case "permission_column" -> applyPermissionColumn((PermissionColumnRuleEvent) event, action, actor, eventTime, createTime);
                default -> Mono.just(ApplyResult.unsupported("unknown table " + businessTable));
            };
        } catch (ClassCastException ex) {
            return Mono.just(ApplyResult.invalidData("event type mismatch for " + businessTable));
        }
    }

    private String listJson(List<?> values, boolean emptyAsNull) {
        if (!emptyAsNull && (values == null || values.isEmpty())) {
            return "[]";
        }
        if (values == null || values.isEmpty()) {
            return null;
        }
        try {
            return objectMapper.writeValueAsString(values);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("failed to serialize list", ex);
        }
    }

    private Mono<ApplyResult> applyUser(SysUserEvent event, String action, String actor,
                                        LocalDateTime eventTime, LocalDateTime createTime) {
        long id = event.getEntityId();
        return dispatch(action, id, new MonoActions() {
            @Override
            public Mono<ApplyResult> create() {
                return exists("sys_user", id).flatMap(exists -> {
                    if (exists) {
                        return Mono.just(ApplyResult.ignored("create ignored, row exists id=" + id));
                    }
                    DatabaseClient.GenericExecuteSpec spec = query("""
                            insert into sys_user (id, username, password, phone, avatar, email, sex, lock_status,
                                dept_id, create_by, update_by, create_time, update_time, delete_status, version)
                            values (:id, :username, :password, :phone, :avatar, :email, :sex, :lockStatus,
                                :deptId, :createBy, :updateBy, :createTime, :updateTime, :deleteStatus, 0)
                            """)
                            .bind("id", id)
                            .bind("username", event.getUsername())
                            .bind("password", event.getPassword())
                            .bind("createBy", actor)
                            .bind("createTime", createTime)
                            .bind("updateBy", actor)
                            .bind("updateTime", eventTime)
                            .bind("deleteStatus", Boolean.TRUE.equals(event.getDeleteStatus()));
                    spec = nullable(spec, "phone", event.getPhone(), String.class);
                    spec = nullable(spec, "avatar", event.getAvatar(), String.class);
                    spec = nullable(spec, "email", event.getEmail(), String.class);
                    spec = nullable(spec, "sex", event.getSex(), Boolean.class);
                    spec = nullable(spec, "lockStatus", event.getLockStatus(), Boolean.class);
                    spec = nullable(spec, "deptId", event.getDeptId(), Long.class);
                    return finish(spec, "inserted user id=" + id);
                });
            }

            @Override
            public Mono<ApplyResult> update() {
                return updateExisting("sys_user", id, () -> {
                    DatabaseClient.GenericExecuteSpec spec = query("""
                            update sys_user set username = :username, password = :password, phone = :phone,
                                avatar = :avatar, email = :email, sex = :sex, lock_status = :lockStatus,
                                dept_id = :deptId, update_by = :updateBy, update_time = :updateTime,
                                version = version + 1 where id = :id
                            """)
                            .bind("id", id)
                            .bind("username", event.getUsername())
                            .bind("password", event.getPassword())
                            .bind("updateBy", actor)
                            .bind("updateTime", eventTime);
                    spec = nullable(spec, "phone", event.getPhone(), String.class);
                    spec = nullable(spec, "avatar", event.getAvatar(), String.class);
                    spec = nullable(spec, "email", event.getEmail(), String.class);
                    spec = nullable(spec, "sex", event.getSex(), Boolean.class);
                    spec = nullable(spec, "lockStatus", event.getLockStatus(), Boolean.class);
                    spec = nullable(spec, "deptId", event.getDeptId(), Long.class);
                    return finish(spec, "updated user id=" + id);
                });
            }
        }, "sys_user", actor, eventTime);
    }

    private Mono<ApplyResult> applyRole(SysRoleEvent event, String action, String actor,
                                        LocalDateTime eventTime, LocalDateTime createTime) {
        long id = event.getEntityId();
        return dispatch(action, id, new MonoActions() {
            @Override
            public Mono<ApplyResult> create() {
                return exists("sys_role", id).flatMap(exists -> {
                    if (exists) {
                        return Mono.just(ApplyResult.ignored("create ignored, row exists id=" + id));
                    }
                    DatabaseClient.GenericExecuteSpec spec = query("""
                            insert into sys_role (id, role_name, role_code, role_desc, role_status, owner_status,
                                dept_id, create_by, update_by, create_time, update_time, delete_status, version)
                            values (:id, :roleName, :roleCode, :roleDesc, :roleStatus, :ownerStatus,
                                :deptId, :createBy, :updateBy, :createTime, :updateTime, :deleteStatus, 0)
                            """)
                            .bind("id", id)
                            .bind("roleName", event.getRoleName())
                            .bind("roleCode", event.getRoleCode())
                            .bind("createBy", actor)
                            .bind("createTime", createTime)
                            .bind("updateBy", actor)
                            .bind("updateTime", eventTime)
                            .bind("deleteStatus", Boolean.TRUE.equals(event.getDeleteStatus()));
                    spec = nullable(spec, "roleDesc", event.getRoleDesc(), String.class);
                    spec = nullable(spec, "roleStatus", Boolean.TRUE.equals(event.getRoleStatus()), Boolean.class);
                    spec = nullable(spec, "ownerStatus", Boolean.TRUE.equals(event.getRoleOwner()), Boolean.class);
                    spec = nullable(spec, "deptId", event.getDeptId(), Long.class);
                    return finish(spec, "inserted role id=" + id);
                });
            }

            @Override
            public Mono<ApplyResult> update() {
                return updateExisting("sys_role", id, () -> {
                    DatabaseClient.GenericExecuteSpec spec = query("""
                            update sys_role set role_name = :roleName, role_code = :roleCode,
                                role_desc = :roleDesc, role_status = :roleStatus, owner_status = :ownerStatus,
                                dept_id = :deptId, update_by = :updateBy, update_time = :updateTime,
                                version = version + 1 where id = :id
                            """)
                            .bind("id", id)
                            .bind("roleName", event.getRoleName())
                            .bind("roleCode", event.getRoleCode())
                            .bind("updateBy", actor)
                            .bind("updateTime", eventTime);
                    spec = nullable(spec, "roleDesc", event.getRoleDesc(), String.class);
                    spec = nullable(spec, "roleStatus", Boolean.TRUE.equals(event.getRoleStatus()), Boolean.class);
                    spec = nullable(spec, "ownerStatus", Boolean.TRUE.equals(event.getRoleOwner()), Boolean.class);
                    spec = nullable(spec, "deptId", event.getDeptId(), Long.class);
                    return finish(spec, "updated role id=" + id);
                });
            }
        }, "sys_role", actor, eventTime);
    }

    private Mono<ApplyResult> applyMenu(SysMenuEvent event, String action, String actor,
                                        LocalDateTime eventTime, LocalDateTime createTime) {
        long id = event.getEntityId();
        return dispatch(action, id, new MonoActions() {
            @Override
            public Mono<ApplyResult> create() {
                return exists("sys_menu", id).flatMap(exists -> {
                    if (exists) {
                        return Mono.just(ApplyResult.ignored("create ignored, row exists id=" + id));
                    }
                    DatabaseClient.GenericExecuteSpec spec = menuSpec("""
                            insert into sys_menu (id, parent_id, name, path, component, api, redirect, permission,
                                sort_order, title, affix_tab, no_basic_layout, icon, menu_type, visible, embedded,
                                menu_status, dept_id, create_by, update_by, create_time, update_time,
                                delete_status, version, tree_path, depth)
                            values (:id, :parentId, :name, :path, :component, :api, :redirect, :permission,
                                :sortOrder, :title, :affixTab, :noBasicLayout, :icon, :menuType, :visible, :embedded,
                                :menuStatus, :deptId, :createBy, :updateBy, :createTime, :updateTime,
                                :deleteStatus, 0, :treePath, :depth)
                            """, event, id, actor, eventTime)
                            .bind("createBy", actor)
                            .bind("createTime", createTime)
                            .bind("deleteStatus", Boolean.TRUE.equals(event.getDeleteStatus()));
                    return finish(spec, "inserted menu id=" + id);
                });
            }

            @Override
            public Mono<ApplyResult> update() {
                return updateExisting("sys_menu", id, () -> finish(menuSpec("""
                        update sys_menu set parent_id = :parentId, name = :name, path = :path,
                            component = :component, api = :api, redirect = :redirect, permission = :permission,
                            sort_order = :sortOrder, title = :title, affix_tab = :affixTab,
                            no_basic_layout = :noBasicLayout, icon = :icon, menu_type = :menuType,
                            visible = :visible, embedded = :embedded, menu_status = :menuStatus, dept_id = :deptId,
                            tree_path = :treePath, depth = :depth, update_by = :updateBy,
                            update_time = :updateTime, version = version + 1 where id = :id
                        """, event, id, actor, eventTime), "updated menu id=" + id));
            }
        }, "sys_menu", actor, eventTime);
    }

    private DatabaseClient.GenericExecuteSpec menuSpec(String sql, SysMenuEvent event, long id,
                                                       String actor, LocalDateTime eventTime) {
        DatabaseClient.GenericExecuteSpec spec = query(sql)
                .bind("id", id)
                .bind("name", event.getName())
                .bind("sortOrder", event.getSortOrder())
                .bind("menuType", event.getMenuType())
                .bind("updateBy", actor)
                .bind("updateTime", eventTime);
        spec = nullable(spec, "parentId", event.getParentId(), Long.class);
        spec = nullable(spec, "title", event.getTitle(), String.class);
        spec = nullable(spec, "path", event.getMenuPath(), String.class);
        spec = nullable(spec, "component", event.getComponent(), String.class);
        spec = nullable(spec, "api", event.getApi(), String.class);
        spec = nullable(spec, "redirect", event.getMenuRedirect(), String.class);
        spec = nullable(spec, "permission", event.getPermission(), String.class);
        spec = nullable(spec, "affixTab", event.getAffixTab(), Boolean.class);
        spec = nullable(spec, "noBasicLayout", event.getNoBasicLayout(), Boolean.class);
        spec = nullable(spec, "icon", event.getIcon(), String.class);
        spec = nullable(spec, "visible", event.getVisible(), Boolean.class);
        spec = nullable(spec, "embedded", event.getEmbedded(), Boolean.class);
        spec = nullable(spec, "menuStatus", event.getMenuStatus(), Boolean.class);
        spec = nullable(spec, "deptId", event.getDeptId(), Long.class);
        spec = nullable(spec, "treePath", event.getTreePath(), String.class);
        spec = nullable(spec, "depth", event.getDepth(), Integer.class);
        return spec;
    }

    private Mono<ApplyResult> applyUserRole(SysUserRoleEvent event, String action, String actor,
                                            LocalDateTime eventTime, LocalDateTime createTime) {
        long id = event.getEntityId();
        return dispatch(action, id, new MonoActions() {
            @Override
            public Mono<ApplyResult> create() {
                return exists("sys_user_role", id).flatMap(exists -> {
                    if (exists) {
                        return Mono.just(ApplyResult.ignored("create ignored, row exists id=" + id));
                    }
                    DatabaseClient.GenericExecuteSpec spec = query("""
                            insert into sys_user_role (id, user_id, role_id, dept_id,
                                create_by, update_by, create_time, update_time, delete_status, version)
                            values (:id, :userId, :roleId, :deptId,
                                :createBy, :updateBy, :createTime, :updateTime, :deleteStatus, 0)
                            """)
                            .bind("id", id)
                            .bind("userId", event.getUserId())
                            .bind("roleId", event.getRoleId())
                            .bind("createBy", actor)
                            .bind("createTime", createTime)
                            .bind("updateBy", actor)
                            .bind("updateTime", eventTime)
                            .bind("deleteStatus", Boolean.TRUE.equals(event.getDeleteStatus()));
                    spec = nullable(spec, "deptId", event.getDeptId(), Long.class);
                    return finish(spec, "inserted user_role id=" + id);
                });
            }

            @Override
            public Mono<ApplyResult> update() {
                return updateExisting("sys_user_role", id, () -> {
                    DatabaseClient.GenericExecuteSpec spec = query("""
                            update sys_user_role set user_id = :userId, role_id = :roleId, dept_id = :deptId,
                                update_by = :updateBy, update_time = :updateTime, version = version + 1 where id = :id
                            """)
                            .bind("id", id)
                            .bind("userId", event.getUserId())
                            .bind("roleId", event.getRoleId())
                            .bind("updateBy", actor)
                            .bind("updateTime", eventTime);
                    spec = nullable(spec, "deptId", event.getDeptId(), Long.class);
                    return finish(spec, "updated user_role id=" + id);
                });
            }
        }, "sys_user_role", actor, eventTime);
    }

    private Mono<ApplyResult> applyUserPost(SysUserPostEvent event, String action, String actor,
                                            LocalDateTime eventTime, LocalDateTime createTime) {
        long id = event.getEntityId();
        return dispatch(action, id, new MonoActions() {
            @Override
            public Mono<ApplyResult> create() {
                return exists("sys_user_post", id).flatMap(exists -> {
                    if (exists) {
                        return Mono.just(ApplyResult.ignored("create ignored, row exists id=" + id));
                    }
                    DatabaseClient.GenericExecuteSpec spec = query("""
                            insert into sys_user_post (id, user_id, post_id,
                                create_by, update_by, create_time, update_time, delete_status, version)
                            values (:id, :userId, :postId, :createBy, :updateBy, :createTime, :updateTime,
                                :deleteStatus, 0)
                            """)
                            .bind("id", id)
                            .bind("userId", event.getUserId())
                            .bind("postId", event.getPostId())
                            .bind("createBy", actor)
                            .bind("createTime", createTime)
                            .bind("updateBy", actor)
                            .bind("updateTime", eventTime)
                            .bind("deleteStatus", Boolean.TRUE.equals(event.getDeleteStatus()));
                    return finish(spec, "inserted user_post id=" + id);
                });
            }

            @Override
            public Mono<ApplyResult> update() {
                return updateExisting("sys_user_post", id, () -> query("""
                        update sys_user_post set user_id = :userId, post_id = :postId,
                            update_by = :updateBy, update_time = :updateTime, version = version + 1 where id = :id
                        """)
                        .bind("id", id)
                        .bind("userId", event.getUserId())
                        .bind("postId", event.getPostId())
                        .bind("updateBy", actor)
                        .bind("updateTime", eventTime)
                        .fetch().rowsUpdated()
                        .then(Mono.just(ApplyResult.applied("updated user_post id=" + id))));
            }
        }, "sys_user_post", actor, eventTime);
    }

    private Mono<ApplyResult> applyPermissionRow(PermissionRowEvent event, String action, String actor,
                                                 LocalDateTime eventTime, LocalDateTime createTime) {
        long id = event.getEntityId();
        return dispatch(action, id, new MonoActions() {
            @Override
            public Mono<ApplyResult> create() {
                return exists("permission_row", id).flatMap(exists -> {
                    if (exists) {
                        return Mono.just(ApplyResult.ignored("create ignored, row exists id=" + id));
                    }
                    DatabaseClient.GenericExecuteSpec spec = query("""
                            insert into permission_row (id, role_id, menu_id, dept_ids, dept_tree_ids,
                                post_ids, user_ids, create_by, update_by, create_time, update_time,
                                delete_status, version)
                            values (:id, :roleId, :menuId, :deptIds, :deptTreeIds,
                                :postIds, :userIds, :createBy, :updateBy, :createTime, :updateTime,
                                :deleteStatus, 0)
                            """)
                            .bind("id", id)
                            .bind("roleId", event.getRoleId())
                            .bind("menuId", event.getMenuId())
                            .bind("createBy", actor)
                            .bind("createTime", createTime)
                            .bind("updateBy", actor)
                            .bind("updateTime", eventTime)
                            .bind("deleteStatus", Boolean.TRUE.equals(event.getDeleteStatus()));
                    spec = bindRowLists(spec, event);
                    return finish(spec, "inserted permission_row id=" + id);
                });
            }

            @Override
            public Mono<ApplyResult> update() {
                return updateExisting("permission_row", id, () -> {
                    DatabaseClient.GenericExecuteSpec spec = query("""
                            update permission_row set role_id = :roleId, menu_id = :menuId,
                                dept_ids = :deptIds, dept_tree_ids = :deptTreeIds,
                                post_ids = :postIds, user_ids = :userIds,
                                update_by = :updateBy, update_time = :updateTime, version = version + 1
                            where id = :id
                            """)
                            .bind("id", id)
                            .bind("roleId", event.getRoleId())
                            .bind("menuId", event.getMenuId())
                            .bind("updateBy", actor)
                            .bind("updateTime", eventTime);
                    spec = bindRowLists(spec, event);
                    return finish(spec, "updated permission_row id=" + id);
                });
            }
        }, "permission_row", actor, eventTime);
    }

    private DatabaseClient.GenericExecuteSpec bindRowLists(DatabaseClient.GenericExecuteSpec spec,
                                                            PermissionRowEvent event) {
        spec = nullable(spec, "deptIds", listJson(event.getDeptIds(), true), String.class);
        spec = nullable(spec, "deptTreeIds", listJson(event.getDeptTreeIds(), true), String.class);
        spec = nullable(spec, "postIds", listJson(event.getPostIds(), true), String.class);
        spec = nullable(spec, "userIds", listJson(event.getUserIds(), true), String.class);
        return spec;
    }

    private Mono<ApplyResult> applyPermissionScope(PermissionScopeEvent event, String action, String actor,
                                                   LocalDateTime eventTime, LocalDateTime createTime) {
        long id = event.getEntityId();
        return dispatch(action, id, new MonoActions() {
            @Override
            public Mono<ApplyResult> create() {
                return exists("permission_scope", id).flatMap(exists -> {
                    if (exists) {
                        return Mono.just(ApplyResult.ignored("create ignored, row exists id=" + id));
                    }
                    DatabaseClient.GenericExecuteSpec spec = query("""
                            insert into permission_scope (id, role_id, target_class, dept_ids, dept_tree_ids,
                                post_ids, user_ids, role_ids, create_by, update_by, create_time, update_time,
                                delete_status, version)
                            values (:id, :roleId, :targetClass, :deptIds, :deptTreeIds,
                                :postIds, :userIds, :roleIds, :createBy, :updateBy, :createTime, :updateTime,
                                :deleteStatus, 0)
                            """)
                            .bind("id", id)
                            .bind("roleId", event.getRoleId())
                            .bind("targetClass", event.getTargetClass())
                            .bind("createBy", actor)
                            .bind("createTime", createTime)
                            .bind("updateBy", actor)
                            .bind("updateTime", eventTime)
                            .bind("deleteStatus", Boolean.TRUE.equals(event.getDeleteStatus()));
                    spec = bindScopeLists(spec, event.getDeptIds(), event.getDeptTreeIds(), event.getPostIds(),
                            event.getUserIds(), event.getRoleIds());
                    return finish(spec, "inserted permission_scope id=" + id);
                });
            }

            @Override
            public Mono<ApplyResult> update() {
                return updateExisting("permission_scope", id, () -> {
                    DatabaseClient.GenericExecuteSpec spec = query("""
                            update permission_scope set role_id = :roleId, target_class = :targetClass,
                                dept_ids = :deptIds, dept_tree_ids = :deptTreeIds,
                                post_ids = :postIds, user_ids = :userIds, role_ids = :roleIds,
                                update_by = :updateBy, update_time = :updateTime, version = version + 1
                            where id = :id
                            """)
                            .bind("id", id)
                            .bind("roleId", event.getRoleId())
                            .bind("targetClass", event.getTargetClass())
                            .bind("updateBy", actor)
                            .bind("updateTime", eventTime);
                    spec = bindScopeLists(spec, event.getDeptIds(), event.getDeptTreeIds(), event.getPostIds(),
                            event.getUserIds(), event.getRoleIds());
                    return finish(spec, "updated permission_scope id=" + id);
                });
            }
        }, "permission_scope", actor, eventTime);
    }

    private DatabaseClient.GenericExecuteSpec bindScopeLists(DatabaseClient.GenericExecuteSpec spec,
                                                              List<Long> deptIds, List<Long> deptTreeIds,
                                                              List<Long> postIds, List<Long> userIds,
                                                              List<Long> roleIds) {
        spec = nullable(spec, "deptIds", listJson(deptIds, true), String.class);
        spec = nullable(spec, "deptTreeIds", listJson(deptTreeIds, true), String.class);
        spec = nullable(spec, "postIds", listJson(postIds, true), String.class);
        spec = nullable(spec, "userIds", listJson(userIds, true), String.class);
        spec = nullable(spec, "roleIds", listJson(roleIds, true), String.class);
        return spec;
    }

    private Mono<ApplyResult> applyPermissionColumn(PermissionColumnRuleEvent event, String action, String actor,
                                                    LocalDateTime eventTime, LocalDateTime createTime) {
        long id = event.getEntityId();
        return dispatch(action, id, new MonoActions() {
            @Override
            public Mono<ApplyResult> create() {
                return exists("permission_column", id).flatMap(exists -> {
                    if (exists) {
                        return Mono.just(ApplyResult.ignored("create ignored, row exists id=" + id));
                    }
                    DatabaseClient.GenericExecuteSpec spec = query("""
                            insert into permission_column (id, menu_id, target_class, action, excluded_fields,
                                role_ids, dept_ids, post_ids, user_ids, dept_tree_ids,
                                create_by, update_by, create_time, update_time, delete_status, version)
                            values (:id, :menuId, :targetClass, :action, :excludedFields,
                                :roleIds, :deptIds, :postIds, :userIds, :deptTreeIds,
                                :createBy, :updateBy, :createTime, :updateTime, :deleteStatus, 0)
                            """)
                            .bind("id", id)
                            .bind("targetClass", event.getTargetClass())
                            .bind("action", event.getRuleAction())
                            .bind("excludedFields", listJson(event.getExcludedFields(), false))
                            .bind("createBy", actor)
                            .bind("createTime", createTime)
                            .bind("updateBy", actor)
                            .bind("updateTime", eventTime)
                            .bind("deleteStatus", Boolean.TRUE.equals(event.getDeleteStatus()));
                    spec = nullable(spec, "menuId", event.getMenuId(), Long.class);
                    spec = bindColumnLists(spec, event);
                    return finish(spec, "inserted permission_column id=" + id);
                });
            }

            @Override
            public Mono<ApplyResult> update() {
                return updateExisting("permission_column", id, () -> {
                    DatabaseClient.GenericExecuteSpec spec = query("""
                            update permission_column set menu_id = :menuId, target_class = :targetClass,
                                action = :action, excluded_fields = :excludedFields,
                                role_ids = :roleIds, dept_ids = :deptIds, post_ids = :postIds,
                                user_ids = :userIds, dept_tree_ids = :deptTreeIds,
                                update_by = :updateBy, update_time = :updateTime, version = version + 1
                            where id = :id
                            """)
                            .bind("id", id)
                            .bind("targetClass", event.getTargetClass())
                            .bind("action", event.getRuleAction())
                            .bind("excludedFields", listJson(event.getExcludedFields(), false))
                            .bind("updateBy", actor)
                            .bind("updateTime", eventTime);
                    spec = nullable(spec, "menuId", event.getMenuId(), Long.class);
                    spec = bindColumnLists(spec, event);
                    return finish(spec, "updated permission_column id=" + id);
                });
            }
        }, "permission_column", actor, eventTime);
    }

    private DatabaseClient.GenericExecuteSpec bindColumnLists(DatabaseClient.GenericExecuteSpec spec,
                                                               PermissionColumnRuleEvent event) {
        spec = nullable(spec, "roleIds", listJson(event.getRoleIds(), true), String.class);
        spec = nullable(spec, "deptIds", listJson(event.getDeptIds(), true), String.class);
        spec = nullable(spec, "postIds", listJson(event.getPostIds(), true), String.class);
        spec = nullable(spec, "userIds", listJson(event.getUserIds(), true), String.class);
        spec = nullable(spec, "deptTreeIds", listJson(event.getDeptTreeIds(), true), String.class);
        return spec;
    }

    private Mono<ApplyResult> dispatch(String action, long id, MonoActions actions,
                                       String table, String actor, LocalDateTime eventTime) {
        return switch (action) {
            case ActionDomainEvent.CREATED -> actions.create();
            case ActionDomainEvent.UPDATED -> actions.update();
            case ActionDomainEvent.DELETED -> changeDeleteStatus(table, id, true, actor, eventTime, false);
            case ActionDomainEvent.RESTORED -> changeDeleteStatus(table, id, false, actor, eventTime, true);
            case ActionDomainEvent.WIPED -> wipe(table, id);
            default -> Mono.just(ApplyResult.unsupported("unsupported action " + action));
        };
    }

    private Mono<ApplyResult> changeDeleteStatus(String table, long id, boolean deleteStatus,
                                                 String actor, LocalDateTime eventTime, boolean requireRow) {
        Mono<Boolean> check = requireRow ? exists(table, id) : Mono.just(true);
        return check.flatMap(exists -> {
            if (!exists) {
                return Mono.just(ApplyResult.missingRow(
                        (deleteStatus ? "delete" : "restore") + " zero rows id=" + id));
            }
            return query("update " + table + " set delete_status = :deleteStatus, update_by = :updateBy, "
                    + "update_time = :updateTime, version = version + 1 where id = :id")
                    .bind("id", id)
                    .bind("deleteStatus", deleteStatus)
                    .bind("updateBy", actor)
                    .bind("updateTime", eventTime)
                    .fetch().rowsUpdated()
                    .then(Mono.just(ApplyResult.applied(
                            (deleteStatus ? "deleted" : "restored") + " id=" + id)));
        });
    }

    private Mono<ApplyResult> wipe(String table, long id) {
        return query("delete from " + table + " where id = :id")
                .bind("id", id)
                .fetch().rowsUpdated()
                .then(Mono.just(ApplyResult.applied("wiped id=" + id)));
    }

    private Mono<ApplyResult> updateExisting(String table, long id, java.util.function.Supplier<Mono<ApplyResult>> update) {
        return exists(table, id).flatMap(exists -> {
            if (!exists) {
                return Mono.just(ApplyResult.missingRow("update zero rows id=" + id));
            }
            return update.get();
        });
    }

    private Mono<ApplyResult> finish(DatabaseClient.GenericExecuteSpec spec, String detail) {
        return spec.fetch().rowsUpdated().then(Mono.just(ApplyResult.applied(detail)));
    }

    private Mono<Boolean> exists(String table, long id) {
        return query("select count(*) as total from " + table + " where id = :id")
                .bind("id", id)
                .map((row, metadata) -> {
                    Object value = row.get("total");
                    return value instanceof Number number && number.longValue() > 0;
                })
                .one();
    }

    private DatabaseClient.GenericExecuteSpec nullable(DatabaseClient.GenericExecuteSpec spec,
                                                       String name, Object value, Class<?> type) {
        if (value == null) {
            return spec.bindNull(name, type);
        }
        return spec.bind(name, value);
    }

    private DatabaseClient.GenericExecuteSpec query(String sql) {
        return r2dbcEntityTemplate.getDatabaseClient().sql(sql);
    }

    private interface MonoActions {
        Mono<ApplyResult> create();

        Mono<ApplyResult> update();
    }

    public record ApplyResult(Type type, String detail) {

        public enum Type {
            APPLIED, IGNORED, MISSING_ROW, UNSUPPORTED, INVALID_DATA
        }

        public static ApplyResult applied(String detail) {
            return new ApplyResult(Type.APPLIED, detail);
        }

        public static ApplyResult ignored(String detail) {
            return new ApplyResult(Type.IGNORED, detail);
        }

        public static ApplyResult missingRow(String detail) {
            return new ApplyResult(Type.MISSING_ROW, detail);
        }

        public static ApplyResult unsupported(String detail) {
            return new ApplyResult(Type.UNSUPPORTED, detail);
        }

        public static ApplyResult invalidData(String detail) {
            return new ApplyResult(Type.INVALID_DATA, detail);
        }
    }
}
