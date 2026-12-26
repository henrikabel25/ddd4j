package com.ddd4j.infrastructure.persistence;

import com.ddd4j.domain.AbstractEventSourcingAggregateRoot;
import com.ddd4j.domain.DomainEvent;
import com.ddd4j.domain.dict.SysDictDomain;
import com.ddd4j.domain.dict.SysDictItemDomain;
import com.ddd4j.domain.dict.event.SysDictItemWipedEvent;
import com.ddd4j.domain.dict.event.SysDictWipedEvent;
import com.ddd4j.domain.event.ActionDomainEvent;
import com.ddd4j.domain.event.EventTable;
import com.ddd4j.domain.menu.SysMenuDomain;
import com.ddd4j.domain.permissionColumn.PermissionColumnRuleBasicInfo;
import com.ddd4j.domain.permissionColumn.PermissionColumnRuleDomain;
import com.ddd4j.domain.permissionRow.PermissionRowBasicInfo;
import com.ddd4j.domain.permissionRow.PermissionRowDomain;
import com.ddd4j.domain.permissionRow.PermissionScopeDomain;
import com.ddd4j.domain.post.SysPostDomain;
import com.ddd4j.domain.post.event.SysPostWipedEvent;
import com.ddd4j.domain.role.SysRoleDomain;
import com.ddd4j.domain.user.SysUserDomain;
import com.ddd4j.domain.user.SysUserPostDomain;
import com.ddd4j.domain.user.SysUserRoleDomain;
import com.ddd4j.infrastructure.persistence.WriteLookupIndexStore.LookupKey;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

@Component
@RequiredArgsConstructor
public class WriteLookupIndexSynchronizer {

    public static final String TYPE_SYS_USER = "SYS_USER";
    public static final String TYPE_SYS_ROLE = "SYS_ROLE";
    public static final String TYPE_SYS_MENU = "SYS_MENU";
    public static final String TYPE_SYS_POST = "SYS_POST";
    public static final String TYPE_SYS_DICT = "SYS_DICT";
    public static final String TYPE_SYS_DICT_ITEM = "SYS_DICT_ITEM";
    public static final String TYPE_SYS_USER_ROLE = "SYS_USER_ROLE";
    public static final String TYPE_SYS_USER_POST = "SYS_USER_POST";
    public static final String TYPE_PERMISSION_ROW = "PERMISSION_ROW";
    public static final String TYPE_PERMISSION_SCOPE = "PERMISSION_SCOPE";
    public static final String TYPE_PERMISSION_COLUMN = "PERMISSION_COLUMN";

    private final WriteLookupIndexStore store;

    public Mono<Void> synchronize(String eventTable, AbstractEventSourcingAggregateRoot aggregateRoot,
                                  List<DomainEvent> domainEvents) {
        String entityType = entityTypeOf(eventTable);
        if (entityType == null || domainEvents == null || domainEvents.isEmpty()) {
            return Mono.empty();
        }
        Long entityId = domainEvents.getFirst().getEntityId();
        if (entityId == null || entityId <= 0) {
            return Mono.empty();
        }
        if (isWiped(domainEvents.getLast())) {
            return store.lockEntityMarker(entityType, entityId)
                    .then(store.deleteEntityKeys(entityType, entityId));
        }
        List<LookupKey> keys = keysOf(entityType, aggregateRoot);
        if (keys == null) {
            return Mono.empty();
        }
        return store.lockEntityMarker(entityType, entityId)
                .then(store.replaceEntityKeys(entityType, entityId, keys));
    }

    public Mono<Void> replaceEntity(String entityType, Long entityId, AbstractEventSourcingAggregateRoot aggregateRoot) {
        List<LookupKey> keys = keysOf(entityType, aggregateRoot);
        if (keys == null) {
            return Mono.empty();
        }
        return store.lockEntityMarker(entityType, entityId)
                .then(store.replaceEntityKeys(entityType, entityId, keys));
    }

    public Mono<Void> deleteEntity(String entityType, Long entityId) {
        return store.lockEntityMarker(entityType, entityId)
                .then(store.deleteEntityKeys(entityType, entityId));
    }

    public static String entityTypeOf(String eventTable) {
        if (eventTable == null) {
            return null;
        }
        if (EventTable.SYS_USER.eventTable().equals(eventTable)) {
            return TYPE_SYS_USER;
        }
        if (EventTable.SYS_ROLE.eventTable().equals(eventTable)) {
            return TYPE_SYS_ROLE;
        }
        if (EventTable.SYS_MENU.eventTable().equals(eventTable)) {
            return TYPE_SYS_MENU;
        }
        if (EventTable.SYS_POST.eventTable().equals(eventTable)) {
            return TYPE_SYS_POST;
        }
        if (EventTable.SYS_DICT.eventTable().equals(eventTable)) {
            return TYPE_SYS_DICT;
        }
        if (EventTable.SYS_DICT_ITEM.eventTable().equals(eventTable)) {
            return TYPE_SYS_DICT_ITEM;
        }
        if (EventTable.SYS_USER_ROLE.eventTable().equals(eventTable)) {
            return TYPE_SYS_USER_ROLE;
        }
        if (EventTable.SYS_USER_POST.eventTable().equals(eventTable)) {
            return TYPE_SYS_USER_POST;
        }
        if (EventTable.PERMISSION_ROW.eventTable().equals(eventTable)) {
            return TYPE_PERMISSION_ROW;
        }
        if (EventTable.PERMISSION_SCOPE.eventTable().equals(eventTable)) {
            return TYPE_PERMISSION_SCOPE;
        }
        if (EventTable.PERMISSION_COLUMN.eventTable().equals(eventTable)) {
            return TYPE_PERMISSION_COLUMN;
        }
        return null;
    }

    public static boolean isWiped(DomainEvent event) {
        if (event instanceof ActionDomainEvent actionEvent) {
            return ActionDomainEvent.WIPED.equals(actionEvent.getAction());
        }
        return event instanceof SysPostWipedEvent
                || event instanceof SysDictWipedEvent
                || event instanceof SysDictItemWipedEvent;
    }

    private List<LookupKey> keysOf(String entityType, Object domain) {
        List<LookupKey> keys = new ArrayList<>();
        switch (entityType) {
            case TYPE_SYS_USER -> {
                if (!(domain instanceof SysUserDomain user)) {
                    return null;
                }
                if (user.getAccount() != null && user.getAccount().getUsername() != null) {
                    add(keys, "USERNAME", user.getAccount().getUsername().value());
                }
            }
            case TYPE_SYS_ROLE -> {
                if (!(domain instanceof SysRoleDomain role)) {
                    return null;
                }
                if (role.getRoleBasicInfo() != null) {
                    add(keys, "ROLE_CODE", role.getRoleBasicInfo().roleCode());
                    if (Boolean.TRUE.equals(role.getRoleBasicInfo().roleOwner())
                            && !Boolean.TRUE.equals(role.getDeleteStatus())) {
                        add(keys, "ROLE_OWNER", "1");
                    }
                }
            }
            case TYPE_SYS_MENU -> {
                if (!(domain instanceof SysMenuDomain menu)) {
                    return null;
                }
                if (menu.getButton() != null) {
                    add(keys, "API", menu.getButton().api());
                }
                if (menu.getMenu() != null) {
                    add(keys, "COMPONENT", menu.getMenu().component());
                }
                if (menu.getParentId() != null) {
                    add(keys, "PARENT", menu.getParentId().value());
                }
            }
            case TYPE_SYS_POST -> {
                if (!(domain instanceof SysPostDomain post)) {
                    return null;
                }
                if (post.getPostExtendInfo() != null && post.getPostExtendInfo().parentId() != null) {
                    add(keys, "PARENT", post.getPostExtendInfo().parentId());
                }
            }
            case TYPE_SYS_DICT -> {
                if (!(domain instanceof SysDictDomain)) {
                    return null;
                }
            }
            case TYPE_SYS_DICT_ITEM -> {
                if (!(domain instanceof SysDictItemDomain item)) {
                    return null;
                }
                if (item.getDictId() != null) {
                    add(keys, "DICT", item.getDictId().value());
                }
            }
            case TYPE_SYS_USER_ROLE -> {
                if (!(domain instanceof SysUserRoleDomain link)) {
                    return null;
                }
                if (link.getUserId() != null) {
                    add(keys, "USER", link.getUserId().value());
                }
                if (link.getRoleId() != null) {
                    add(keys, "ROLE", link.getRoleId().value());
                }
            }
            case TYPE_SYS_USER_POST -> {
                if (!(domain instanceof SysUserPostDomain link)) {
                    return null;
                }
                if (link.getUserPostInfo() != null) {
                    add(keys, "USER", link.getUserPostInfo().userId());
                    add(keys, "POST", link.getUserPostInfo().postId());
                }
            }
            case TYPE_PERMISSION_ROW -> {
                if (!(domain instanceof PermissionRowDomain row)) {
                    return null;
                }
                PermissionRowBasicInfo info = row.getPermissionRowBasicInfo();
                if (info != null) {
                    add(keys, "ROLE", info.roleId());
                    add(keys, "MENU", info.menuId());
                }
            }
            case TYPE_PERMISSION_SCOPE -> {
                if (!(domain instanceof PermissionScopeDomain scope)) {
                    return null;
                }
                add(keys, "ROLE", scope.getRoleId());
            }
            case TYPE_PERMISSION_COLUMN -> {
                if (!(domain instanceof PermissionColumnRuleDomain rule)) {
                    return null;
                }
                PermissionColumnRuleBasicInfo info = rule.getPermissionColumnRuleBasicInfo();
                if (info != null) {
                    add(keys, "TARGET", info.targetClass());
                    add(keys, "MENU", rule.getMenuId());
                    addAll(keys, "SUBJECT_ROLE", info.roleIds());
                    addAll(keys, "SUBJECT_DEPT", info.deptIds());
                    addAll(keys, "SUBJECT_DEPT", info.deptTreeIds());
                    addAll(keys, "SUBJECT_POST", info.postIds());
                    addAll(keys, "SUBJECT_USER", info.userIds());
                }
            }
            default -> {
                return null;
            }
        }
        add(keys, "ENTITY", "1");
        return keys;
    }

    private static void add(List<LookupKey> keys, String type, Object value) {
        LookupKey key = LookupKey.of(type, value);
        if (key != null && key.lookupKey() != null && !key.lookupKey().isBlank()) {
            keys.add(key);
        }
    }

    private static void addAll(List<LookupKey> keys, String type, List<Long> values) {
        if (values == null) {
            return;
        }
        values.stream().filter(Objects::nonNull).forEach(value -> add(keys, type, value));
    }
}
