package com.ddd4j.infrastructure.persistence;

import com.ddd4j.domain.auth.ReactiveSecurityUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.data.r2dbc.core.R2dbcEntityTemplate;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.time.LocalDateTime;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

@Component
@RequiredArgsConstructor
public class WriteLookupIndexStore {

    private static final String INSERT_KEY = """
            insert into write_lookup_index
                (entity_type, lookup_type, lookup_key, entity_id, delete_status, version,
                 create_by, create_time, update_by, update_time)
            values (:entityType, :lookupType, :lookupKey, :entityId, 0, 0,
                    :createBy, :createTime, :createBy, :createTime)
            """;

    private static final String INSERT_IGNORE_SENTINEL = """
            insert ignore into write_lookup_index
                (entity_type, lookup_type, lookup_key, entity_id, delete_status, version,
                 create_by, create_time, update_by, update_time)
            values (:entityType, :lookupType, :lookupKey, :entityId, 0, 0,
                    :createBy, :createTime, :createBy, :createTime)
            """;

    private static final String FIND_CANDIDATES = """
            select distinct entity_id from write_lookup_index
            where entity_type = :entityType and lookup_type = :lookupType
              and lookup_key = :lookupKey and entity_id > 0
            order by entity_id asc
            """;

    private static final String DELETE_ENTITY_KEYS = """
            delete from write_lookup_index
            where entity_type = :entityType and entity_id = :entityId
            """;

    private static final String LOCK_SENTINEL = """
            select id from write_lookup_index
            where entity_type = :entityType and lookup_type = :lookupType
              and lookup_key = :lookupKey and entity_id = 0
            for update
            """;

    private static final String LOCK_ENTITY_MARKER = """
            select id from write_lookup_index
            where entity_type = :entityType and lookup_type = 'ENTITY'
              and lookup_key = '1' and entity_id = :entityId
            for update
            """;

    private static final String SELECT_EVENT_ENTITY_IDS = """
            select distinct entity_id from %s
            where entity_id > :lastId
            order by entity_id asc
            limit :limit
            """;

    private static final Set<String> BACKFILL_TABLES = Set.of(
            "event_sys_user", "event_sys_role", "event_sys_menu", "event_sys_post",
            "event_sys_dict", "event_sys_dict_item", "event_sys_user_role", "event_sys_user_post",
            "event_permission_row", "event_permission_scope", "event_permission_column");

    private final R2dbcEntityTemplate r2dbcEntityTemplate;

    public Mono<List<Long>> findCandidateIds(String entityType, String lookupType, String lookupKey) {
        if (lookupKey == null) {
            return Mono.just(List.of());
        }
        return client(FIND_CANDIDATES)
                .bind("entityType", entityType)
                .bind("lookupType", lookupType)
                .bind("lookupKey", lookupKey)
                .map((row, metadata) -> row.get("entity_id", Long.class))
                .all()
                .collectList();
    }

    public Mono<Void> replaceEntityKeys(String entityType, Long entityId, List<LookupKey> keys) {
        if (entityId == null || entityId <= 0) {
            return Mono.error(new IllegalArgumentException("Entity id must be positive"));
        }
        Set<LookupKey> distinctKeys = new LinkedHashSet<>();
        if (keys != null) {
            for (LookupKey key : keys) {
                if (key != null && key.lookupType() != null && key.lookupKey() != null
                        && !key.lookupKey().isBlank()) {
                    if (key.lookupKey().length() > 255) {
                        return Mono.error(new IllegalArgumentException("Lookup key exceeds 255 characters"));
                    }
                    distinctKeys.add(key);
                }
            }
        }
        distinctKeys.add(LookupKey.entity());
        return ReactiveSecurityUtils.getCurrentUsername()
                .flatMap(username -> {
                    LocalDateTime now = LocalDateTime.now();
                    Mono<Void> delete = deleteEntityKeys(entityType, entityId);
                    Mono<Void> insert = Flux.fromIterable(distinctKeys)
                            .concatMap(key -> client(INSERT_KEY)
                                    .bind("entityType", entityType)
                                    .bind("lookupType", key.lookupType())
                                    .bind("lookupKey", key.lookupKey())
                                    .bind("entityId", entityId)
                                    .bind("createBy", username)
                                    .bind("createTime", now)
                                    .fetch().rowsUpdated()
                                    .then())
                            .then();
                    return delete.then(insert);
                });
    }

    public Mono<Void> deleteEntityKeys(String entityType, Long entityId) {
        if (entityId == null || entityId <= 0) {
            return Mono.empty();
        }
        return client(DELETE_ENTITY_KEYS)
                .bind("entityType", entityType)
                .bind("entityId", entityId)
                .fetch().rowsUpdated()
                .then();
    }

    public Mono<Void> lockOwnerGuard() {
        return ReactiveSecurityUtils.getCurrentUsername()
                .flatMap(username -> {
                    LocalDateTime now = LocalDateTime.now();
                    return client(INSERT_IGNORE_SENTINEL)
                            .bind("entityType", "OWNER_GUARD")
                            .bind("lookupType", "GLOBAL")
                            .bind("lookupKey", "1")
                            .bind("entityId", 0L)
                            .bind("createBy", username)
                            .bind("createTime", now)
                            .fetch().rowsUpdated()
                            .then(client(LOCK_SENTINEL)
                                    .bind("entityType", "OWNER_GUARD")
                                    .bind("lookupType", "GLOBAL")
                                    .bind("lookupKey", "1")
                                    .map((row, metadata) -> row.get("id", Long.class))
                                    .one()
                                    .then());
                });
    }

    public Mono<Void> lockQueryKey(String entityType, String lookupType, String lookupKey) {
        if (lookupKey == null) {
            return Mono.empty();
        }
        return ReactiveSecurityUtils.getCurrentUsername()
                .flatMap(username -> {
                    LocalDateTime now = LocalDateTime.now();
                    return client(INSERT_IGNORE_SENTINEL)
                            .bind("entityType", entityType)
                            .bind("lookupType", lookupType)
                            .bind("lookupKey", lookupKey)
                            .bind("entityId", 0L)
                            .bind("createBy", username)
                            .bind("createTime", now)
                            .fetch().rowsUpdated()
                            .then(client(LOCK_SENTINEL)
                                    .bind("entityType", entityType)
                                    .bind("lookupType", lookupType)
                                    .bind("lookupKey", lookupKey)
                                    .map((row, metadata) -> row.get("id", Long.class))
                                    .one()
                                    .then());
                });
    }

    public Mono<Void> lockEntityMarker(String entityType, Long entityId) {
        if (entityId == null || entityId <= 0) {
            return Mono.empty();
        }
        return ReactiveSecurityUtils.getCurrentUsername()
                .flatMap(username -> {
                    LocalDateTime now = LocalDateTime.now();
                    return client(INSERT_IGNORE_SENTINEL)
                            .bind("entityType", entityType)
                            .bind("lookupType", "ENTITY")
                            .bind("lookupKey", "1")
                            .bind("entityId", entityId)
                            .bind("createBy", username)
                            .bind("createTime", now)
                            .fetch().rowsUpdated()
                            .then(client(LOCK_ENTITY_MARKER)
                                    .bind("entityType", entityType)
                                    .bind("entityId", entityId)
                                    .map((row, metadata) -> row.get("id", Long.class))
                                    .one()
                                    .then());
                });
    }

    public Flux<Long> findEventEntityIdsAfter(String eventTable, long lastId, int limit) {
        if (!BACKFILL_TABLES.contains(eventTable)) {
            return Flux.error(new IllegalArgumentException("Unsupported event table: " + eventTable));
        }
        String sql = String.format(SELECT_EVENT_ENTITY_IDS, eventTable);
        return client(sql)
                .bind("lastId", lastId)
                .bind("limit", Math.max(1, limit))
                .map((row, metadata) -> row.get("entity_id", Long.class))
                .all();
    }

    public Mono<Long> countOwnerGuardSentinel() {
        return client("select count(*) as total from write_lookup_index "
                + "where entity_type = 'OWNER_GUARD' and lookup_type = 'GLOBAL' "
                + "and lookup_key = '1' and entity_id = 0")
                .map((row, metadata) -> {
                    Number total = row.get("total", Number.class);
                    return total == null ? 0L : total.longValue();
                })
                .one();
    }

    private DatabaseClient.GenericExecuteSpec client(String sql) {
        return r2dbcEntityTemplate.getDatabaseClient().sql(sql);
    }

    public record LookupKey(String lookupType, String lookupKey) {

        public static LookupKey of(String lookupType, Object lookupKey) {
            if (lookupType == null || lookupKey == null) {
                return null;
            }
            return new LookupKey(lookupType, String.valueOf(lookupKey));
        }

        public static LookupKey entity() {
            return new LookupKey("ENTITY", "1");
        }
    }
}
